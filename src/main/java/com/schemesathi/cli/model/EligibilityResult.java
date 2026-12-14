package com.schemesathi.cli.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Outcome of comparing one user's profile with one scheme's stored eligibility rules.
 *
 * percentage = conditions met / conditions stored x 100 (rounded). It is NOT a weight or a
 * score invented by the CLI, and it is a recommendation indicator only - never an official
 * government approval. It is null when the scheme has no structured rules at all.
 */
public class EligibilityResult {

    public enum Status {
        ELIGIBLE("ELIGIBLE"),
        INSUFFICIENT_DATA("INSUFFICIENT DATA"),
        NOT_ELIGIBLE("NOT ELIGIBLE");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Outcome { MET, FAILED, INSUFFICIENT_DATA }

    /** The check of one condition (one rule, or one OR-group of alternative rules). */
    public static class CriterionCheck {
        private final String description;
        private final Outcome outcome;
        private final boolean mandatory;
        private final String userValue;

        public CriterionCheck(String description, Outcome outcome, boolean mandatory, String userValue) {
            this.description = description;
            this.outcome = outcome;
            this.mandatory = mandatory;
            this.userValue = userValue;
        }

        public String getDescription() { return description; }
        public Outcome getOutcome() { return outcome; }
        public boolean isMandatory() { return mandatory; }
        public String getUserValue() { return userValue; }
    }

    private long schemeId;
    private String schemeName;
    private String categoryName;
    private String applicationUrl;
    private Status status;
    private Integer percentage;
    private int conditionsMet;
    private int conditionsTotal;
    private boolean basedOnUnverifiedRules;
    private final List<CriterionCheck> checks = new ArrayList<>();

    public long countOutcome(Outcome o) {
        long n = 0;
        for (CriterionCheck c : checks) {
            if (c.getOutcome() == o) {
                n++;
            }
        }
        return n;
    }

    public long getSchemeId() { return schemeId; }
    public void setSchemeId(long schemeId) { this.schemeId = schemeId; }
    public String getSchemeName() { return schemeName; }
    public void setSchemeName(String schemeName) { this.schemeName = schemeName; }
    public String getCategoryName() { return categoryName; }
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }
    public String getApplicationUrl() { return applicationUrl; }
    public void setApplicationUrl(String applicationUrl) { this.applicationUrl = applicationUrl; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public Integer getPercentage() { return percentage; }
    public void setPercentage(Integer percentage) { this.percentage = percentage; }
    public int getConditionsMet() { return conditionsMet; }
    public void setConditionsMet(int conditionsMet) { this.conditionsMet = conditionsMet; }
    public int getConditionsTotal() { return conditionsTotal; }
    public void setConditionsTotal(int conditionsTotal) { this.conditionsTotal = conditionsTotal; }
    public boolean isBasedOnUnverifiedRules() { return basedOnUnverifiedRules; }
    public void setBasedOnUnverifiedRules(boolean basedOnUnverifiedRules) { this.basedOnUnverifiedRules = basedOnUnverifiedRules; }
    public List<CriterionCheck> getChecks() { return checks; }
}
