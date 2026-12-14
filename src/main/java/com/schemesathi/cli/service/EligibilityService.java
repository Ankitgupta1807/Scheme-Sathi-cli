package com.schemesathi.cli.service;

import com.schemesathi.cli.dao.SchemeDAO;
import com.schemesathi.cli.model.EligibilityResult;
import com.schemesathi.cli.model.EligibilityResult.CriterionCheck;
import com.schemesathi.cli.model.EligibilityResult.Outcome;
import com.schemesathi.cli.model.EligibilityResult.Status;
import com.schemesathi.cli.model.EligibilityRule;
import com.schemesathi.cli.model.Scheme;
import com.schemesathi.cli.model.User;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Compares a user's stored profile with every active scheme's stored eligibility rules
 * (existing table eligibility_rules) and ranks the schemes.
 *
 * How a result is computed - nothing is invented:
 *  1. Each rule is checked against the matching profile value -> MET, FAILED or
 *     INSUFFICIENT_DATA (the profile has no value for that attribute).
 *  2. Rules in the group 'default' are separate conditions that must ALL hold (AND).
 *     Rules sharing any other group name are alternatives (OR) and count as ONE condition.
 *  3. percentage = conditions MET / conditions stored x 100, rounded.
 *  4. Status: any mandatory condition FAILED  -> NOT ELIGIBLE
 *             else any mandatory condition unknown -> INSUFFICIENT DATA
 *             else -> ELIGIBLE
 *     A scheme with no stored rules is INSUFFICIENT DATA with no percentage.
 *  5. Sorted by percentage (highest first), then status, then name.
 *
 * The percentage is a recommendation indicator, not an official government decision.
 */
public class EligibilityService {

    private static final String DEFAULT_GROUP = "default";

    private final SchemeDAO schemeDAO;

    public EligibilityService(SchemeDAO schemeDAO) {
        this.schemeDAO = schemeDAO;
    }

    /** Evaluates the user against all active schemes and returns them in descending order. */
    public List<EligibilityResult> checkAll(User user) throws SQLException {
        List<Scheme> schemes = schemeDAO.findAllActive();
        Map<Long, List<EligibilityRule>> rules = schemeDAO.findRulesOfActiveSchemes();
        Map<String, Object> answers = answersFrom(user);
        List<EligibilityResult> results = new ArrayList<>();
        for (Scheme s : schemes) {
            List<EligibilityRule> schemeRules = rules.getOrDefault(s.getId(), Collections.emptyList());
            results.add(evaluate(s, schemeRules, answers));
        }
        sortDescending(results);
        return results;
    }

    /** Results keyed by scheme id (used to show the percentage beside saved schemes). */
    public Map<Long, EligibilityResult> checkAllById(User user) throws SQLException {
        Map<Long, EligibilityResult> map = new HashMap<>();
        for (EligibilityResult r : checkAll(user)) {
            map.put(r.getSchemeId(), r);
        }
        return map;
    }

    // ------------------------------------------------------------------ pure logic (no database)

    /** Maps the profile columns to the attribute codes used in eligibility_rules. Absent = null. */
    public static Map<String, Object> answersFrom(User u) {
        Map<String, Object> a = new HashMap<>();
        a.put("AGE", u.getAge());
        a.put("ANNUAL_INCOME", u.getAnnualIncome());
        a.put("OCCUPATION", u.getOccupationCode());
        a.put("IS_MINORITY", u.getMinority());
        a.put("GENDER", u.getGender());
        a.put("EDUCATION_LEVEL", u.getEducationCode());
        a.put("HAS_DISABILITY", u.getDisability());
        // collected only by the website; used when the profile has them
        a.put("STATE", u.getStateCode());
        a.put("SOCIAL_CATEGORY", u.getSocialCategoryCode());
        a.put("AREA_TYPE", u.getAreaType());
        a.put("EMPLOYMENT_STATUS", u.getEmploymentCode());
        a.put("IS_BPL", u.getBpl());
        return a;
    }

    /** Evaluates one scheme. */
    public static EligibilityResult evaluate(Scheme scheme, List<EligibilityRule> rules, Map<String, Object> answers) {
        EligibilityResult result = new EligibilityResult();
        result.setSchemeId(scheme.getId());
        result.setSchemeName(scheme.getName());
        result.setCategoryName(scheme.getCategoryName());
        result.setApplicationUrl(scheme.getApplicationUrl());

        if (rules == null || rules.isEmpty()) {
            result.setStatus(Status.INSUFFICIENT_DATA);
            result.setPercentage(null);
            result.getChecks().add(new CriterionCheck(
                    "No structured eligibility rules are stored for this scheme - read its official criteria (option 6)",
                    Outcome.INSUFFICIENT_DATA, true, null));
            return result;
        }

        // Build conditions: each 'default' rule alone; rules of a named group together (OR).
        Map<String, List<EligibilityRule>> conditions = new LinkedHashMap<>();
        int solo = 0;
        for (EligibilityRule r : rules) {
            String g = r.getRuleGroup();
            String key = (g == null || g.isBlank() || g.equalsIgnoreCase(DEFAULT_GROUP)) ? "#" + (solo++) : g;
            conditions.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
            if (!r.isVerified()) {
                result.setBasedOnUnverifiedRules(true);
            }
        }

        boolean mandatoryFailed = false;
        boolean mandatoryUnknown = false;
        int met = 0;
        for (List<EligibilityRule> group : conditions.values()) {
            boolean mandatory = false;
            boolean anyMet = false;
            boolean anyUnknown = false;
            List<String> descriptions = new ArrayList<>();
            List<String> values = new ArrayList<>();
            for (EligibilityRule r : group) {
                mandatory |= r.isMandatory();
                Outcome o = evaluateRule(r, answers);
                anyMet |= (o == Outcome.MET);
                anyUnknown |= (o == Outcome.INSUFFICIENT_DATA);
                descriptions.add(describe(r));
                Object v = answers == null ? null : answers.get(r.getAttributeCode());
                String shown = displayValue(r.getAttributeCode(), v);
                if (!values.contains(shown)) {
                    values.add(shown);
                }
            }
            Outcome conditionOutcome = anyMet ? Outcome.MET : (anyUnknown ? Outcome.INSUFFICIENT_DATA : Outcome.FAILED);
            if (conditionOutcome == Outcome.MET) {
                met++;
            } else if (conditionOutcome == Outcome.FAILED && mandatory) {
                mandatoryFailed = true;
            } else if (conditionOutcome == Outcome.INSUFFICIENT_DATA && mandatory) {
                mandatoryUnknown = true;
            }
            result.getChecks().add(new CriterionCheck(String.join(" OR ", descriptions), conditionOutcome,
                    mandatory, String.join(" / ", values)));
        }

        int total = conditions.size();
        result.setConditionsMet(met);
        result.setConditionsTotal(total);
        result.setPercentage((int) Math.round(100.0 * met / total));
        if (mandatoryFailed) {
            result.setStatus(Status.NOT_ELIGIBLE);
        } else if (mandatoryUnknown) {
            result.setStatus(Status.INSUFFICIENT_DATA);
        } else {
            result.setStatus(Status.ELIGIBLE);
        }
        return result;
    }

    /** Highest percentage first; ties: ELIGIBLE, INSUFFICIENT DATA, NOT ELIGIBLE; then by name. */
    public static void sortDescending(List<EligibilityResult> results) {
        results.sort(Comparator
                .comparing((EligibilityResult r) -> r.getPercentage() == null ? -1 : r.getPercentage(), Comparator.reverseOrder())
                .thenComparing(r -> r.getStatus().ordinal())
                .thenComparing(r -> r.getSchemeName().toLowerCase(Locale.ROOT)));
    }

    /** Checks one stored rule. Missing answer or unreadable rule value = INSUFFICIENT_DATA. */
    public static Outcome evaluateRule(EligibilityRule rule, Map<String, Object> answers) {
        Object answer = answers == null ? null : answers.get(rule.getAttributeCode());
        if (answer == null || (answer instanceof String && ((String) answer).isBlank())) {
            return Outcome.INSUFFICIENT_DATA;
        }
        String op = rule.getOperator() == null ? "" : rule.getOperator().toUpperCase(Locale.ROOT);
        List<String> values = parseJsonValues(rule.getValueJson());
        try {
            boolean ok;
            switch (op) {
                case "IS_TRUE":
                    ok = asBoolean(answer);
                    break;
                case "IS_FALSE":
                    ok = !asBoolean(answer);
                    break;
                case "IN":
                case "NOT_IN": {
                    boolean contains = false;
                    String a = String.valueOf(answer).trim();
                    for (String v : values) {
                        if (v != null && v.equalsIgnoreCase(a)) {
                            contains = true;
                            break;
                        }
                    }
                    ok = op.equals("IN") == contains;
                    break;
                }
                case "BETWEEN": {
                    if (values.size() != 2) {
                        return Outcome.INSUFFICIENT_DATA;
                    }
                    double n = asNumber(answer);
                    String min = values.get(0);
                    String max = values.get(1);
                    ok = (min == null || n >= Double.parseDouble(min)) && (max == null || n <= Double.parseDouble(max));
                    break;
                }
                case "EQ":
                case "NEQ": {
                    if (values.size() != 1 || values.get(0) == null) {
                        return Outcome.INSUFFICIENT_DATA;
                    }
                    String v = values.get(0);
                    boolean equal;
                    if (answer instanceof Number) {
                        equal = asNumber(answer) == Double.parseDouble(v);
                    } else if (answer instanceof Boolean) {
                        equal = asBoolean(answer) == Boolean.parseBoolean(v);
                    } else {
                        equal = String.valueOf(answer).trim().equalsIgnoreCase(v);
                    }
                    ok = op.equals("EQ") == equal;
                    break;
                }
                case "GT":
                case "GTE":
                case "LT":
                case "LTE": {
                    if (values.size() != 1 || values.get(0) == null) {
                        return Outcome.INSUFFICIENT_DATA;
                    }
                    double n = asNumber(answer);
                    double limit = Double.parseDouble(values.get(0));
                    ok = op.equals("GT") ? n > limit : op.equals("GTE") ? n >= limit : op.equals("LT") ? n < limit : n <= limit;
                    break;
                }
                default:
                    return Outcome.INSUFFICIENT_DATA;   // unknown operator: never guess
            }
            return ok ? Outcome.MET : Outcome.FAILED;
        } catch (RuntimeException e) {
            return Outcome.INSUFFICIENT_DATA;
        }
    }

    /**
     * Minimal reader for the value_json shapes stored in eligibility_rules:
     * a scalar (1000000, true, "X") or a flat array ([18, 100], ["FARMER","WORKER"], [null, 60]).
     * Returns the values as strings; JSON null becomes Java null.
     */
    public static List<String> parseJsonValues(String json) {
        List<String> out = new ArrayList<>();
        if (json == null) {
            return out;
        }
        String s = json.trim();
        if (s.startsWith("[") && s.endsWith("]")) {
            s = s.substring(1, s.length() - 1);
            StringBuilder current = new StringBuilder();
            boolean inQuotes = false;
            boolean hasToken = false;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '"' && (i == 0 || s.charAt(i - 1) != '\\')) {
                    inQuotes = !inQuotes;
                    current.append(ch);
                    hasToken = true;
                } else if (ch == ',' && !inQuotes) {
                    out.add(scalar(current.toString()));
                    current.setLength(0);
                    hasToken = false;
                } else {
                    current.append(ch);
                    if (!Character.isWhitespace(ch)) {
                        hasToken = true;
                    }
                }
            }
            if (hasToken) {
                out.add(scalar(current.toString()));
            }
        } else if (!s.isEmpty()) {
            out.add(scalar(s));
        }
        return out;
    }

    private static String scalar(String token) {
        String t = token.trim();
        if (t.equals("null")) {
            return null;
        }
        if (t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")) {
            return t.substring(1, t.length() - 1).replace("\\\"", "\"");
        }
        return t;
    }

    private static double asNumber(Object answer) {
        if (answer instanceof Number) {
            return ((Number) answer).doubleValue();
        }
        return Double.parseDouble(String.valueOf(answer).trim());
    }

    private static boolean asBoolean(Object answer) {
        if (answer instanceof Boolean) {
            return (Boolean) answer;
        }
        String s = String.valueOf(answer).trim().toLowerCase(Locale.ROOT);
        return s.equals("true") || s.equals("1") || s.equals("yes");
    }

    /** Human-readable rule text: the stored description, or attribute/operator/value. */
    public static String describe(EligibilityRule r) {
        if (r.getDescription() != null && !r.getDescription().isBlank()) {
            return r.getDescription();
        }
        return r.getAttributeCode() + " " + r.getOperator() + " " + r.getValueJson();
    }

    /** How the user's own value is shown next to a criterion. */
    public static String displayValue(String attribute, Object v) {
        if (v == null) {
            return "not provided";
        }
        if (v instanceof Boolean) {
            return ((Boolean) v) ? "Yes" : "No";
        }
        if ("ANNUAL_INCOME".equals(attribute) && v instanceof Number) {
            return "Rs " + formatIndian(((Number) v).doubleValue());
        }
        if (v instanceof Double && ((Double) v) == Math.rint((Double) v)) {
            return String.valueOf(((Double) v).longValue());
        }
        return String.valueOf(v);
    }

    /** 1234567.5 -> "12,34,567.50" (Indian digit grouping); whole amounts have no decimals. */
    public static String formatIndian(double amount) {
        long whole = (long) Math.floor(amount);
        long paise = Math.round((amount - whole) * 100);
        if (paise == 100) {
            whole++;
            paise = 0;
        }
        String digits = Long.toString(whole);
        StringBuilder sb = new StringBuilder();
        if (digits.length() <= 3) {
            sb.append(digits);
        } else {
            String last3 = digits.substring(digits.length() - 3);
            String rest = digits.substring(0, digits.length() - 3);
            StringBuilder head = new StringBuilder();
            for (int i = 0; i < rest.length(); i++) {
                head.append(rest.charAt(i));
                int remaining = rest.length() - i - 1;
                if (remaining > 0 && remaining % 2 == 0) {
                    head.append(',');
                }
            }
            sb.append(head).append(',').append(last3);
        }
        if (paise > 0) {
            sb.append('.').append(paise < 10 ? "0" + paise : Long.toString(paise));
        }
        return sb.toString();
    }
}
