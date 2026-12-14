package com.schemesathi.cli.service;

import com.schemesathi.cli.dao.SavedSchemeDAO;
import com.schemesathi.cli.dao.SchemeDAO;
import com.schemesathi.cli.model.EligibilityResult;
import com.schemesathi.cli.model.SavedScheme;
import com.schemesathi.cli.model.Scheme;
import com.schemesathi.cli.model.User;
import com.schemesathi.cli.util.InputValidator;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Catalogue browsing, search, details and the user's saved schemes. */
public class SchemeService {

    public static final int PAGE_SIZE = 10;
    public static final int MAX_SEARCH_RESULTS = 50;

    /** Outcome of saving one scheme. */
    public enum SaveOutcome { SAVED, ALREADY_SAVED, NOT_FOUND }

    /** Per-scheme result of a multi-save. */
    public static class SaveReport {
        private final long schemeId;
        private final String schemeName;
        private final SaveOutcome outcome;

        public SaveReport(long schemeId, String schemeName, SaveOutcome outcome) {
            this.schemeId = schemeId;
            this.schemeName = schemeName;
            this.outcome = outcome;
        }

        public long getSchemeId() { return schemeId; }
        public String getSchemeName() { return schemeName; }
        public SaveOutcome getOutcome() { return outcome; }
    }

    private final SchemeDAO schemeDAO;
    private final SavedSchemeDAO savedDAO;
    private final EligibilityService eligibilityService;

    public SchemeService(SchemeDAO schemeDAO, SavedSchemeDAO savedDAO, EligibilityService eligibilityService) {
        this.schemeDAO = schemeDAO;
        this.savedDAO = savedDAO;
        this.eligibilityService = eligibilityService;
    }

    public int countActiveSchemes() throws SQLException {
        return schemeDAO.countActiveSchemes();
    }

    public int totalPages() throws SQLException {
        int total = schemeDAO.countActiveSchemes();
        return Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** @param page 1-based page number */
    public List<Scheme> page(int page) throws SQLException {
        int safePage = Math.max(1, page);
        return schemeDAO.findPage(PAGE_SIZE, (safePage - 1) * PAGE_SIZE);
    }

    public List<String[]> categorySummary() throws SQLException {
        return schemeDAO.findCategorySummary();
    }

    /** Name search; wildcards typed by the user are matched literally. */
    public List<Scheme> search(String text) throws ValidationException, SQLException {
        String term = text == null ? "" : text.trim();
        if (term.isEmpty()) {
            throw new ValidationException("Please type part of a scheme name to search.");
        }
        if (term.length() > 100) {
            throw new ValidationException("Search text is too long (maximum 100 characters).");
        }
        String pattern = "%" + InputValidator.escapeLike(term) + "%";
        return schemeDAO.searchByName(pattern, MAX_SEARCH_RESULTS);
    }

    public Scheme details(long schemeId) throws SQLException {
        return schemeDAO.findDetailsById(schemeId);
    }

    /**
     * Saves several schemes for the signed-in user. The user id comes from the session, never
     * from input; duplicates are detected before inserting and, as a last guard, by the
     * table's primary key.
     */
    public List<SaveReport> saveSchemes(long sessionUserId, List<Scheme> chosen) throws SQLException {
        List<SaveReport> reports = new ArrayList<>();
        for (Scheme s : chosen) {
            if (!schemeDAO.isActiveScheme(s.getId())) {
                reports.add(new SaveReport(s.getId(), s.getName(), SaveOutcome.NOT_FOUND));
                continue;
            }
            if (savedDAO.isSaved(sessionUserId, s.getId())) {
                reports.add(new SaveReport(s.getId(), s.getName(), SaveOutcome.ALREADY_SAVED));
                continue;
            }
            try {
                savedDAO.save(sessionUserId, s.getId());
                reports.add(new SaveReport(s.getId(), s.getName(), SaveOutcome.SAVED));
            } catch (SQLIntegrityConstraintViolationException e) {
                reports.add(new SaveReport(s.getId(), s.getName(), SaveOutcome.ALREADY_SAVED));
            }
        }
        return reports;
    }

    /** The signed-in user's saved schemes with the current eligibility percentage beside each. */
    public List<SavedScheme> savedSchemes(User sessionUser) throws SQLException {
        List<SavedScheme> saved = savedDAO.findByUser(sessionUser.getId());
        if (!saved.isEmpty()) {
            Map<Long, EligibilityResult> byId = eligibilityService.checkAllById(sessionUser);
            for (SavedScheme s : saved) {
                EligibilityResult r = byId.get(s.getSchemeId());
                if (r != null) {
                    s.setEligibilityPercentage(r.getPercentage());
                    s.setEligibilityStatus(r.getStatus().label());
                }
            }
        }
        return saved;
    }

    /** @return true when a row of THIS user was deleted */
    public boolean removeSaved(long sessionUserId, long schemeId) throws SQLException {
        return savedDAO.remove(sessionUserId, schemeId) == 1;
    }
}
