package com.schemesathi.cli.model;

import java.time.LocalDateTime;

/** A row of the existing {@code saved_schemes} mapping table joined with the scheme. */
public class SavedScheme {

    private long schemeId;
    private String schemeName;
    private String categoryName;
    private String applicationUrl;
    private LocalDateTime savedAt;      // saved_schemes.created_at (DATETIME, shown as stored)
    private Integer eligibilityPercentage;  // computed from the current profile, if available
    private String eligibilityStatus;

    public long getSchemeId() { return schemeId; }
    public void setSchemeId(long schemeId) { this.schemeId = schemeId; }
    public String getSchemeName() { return schemeName; }
    public void setSchemeName(String schemeName) { this.schemeName = schemeName; }
    public String getCategoryName() { return categoryName; }
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }
    public String getApplicationUrl() { return applicationUrl; }
    public void setApplicationUrl(String applicationUrl) { this.applicationUrl = applicationUrl; }
    public LocalDateTime getSavedAt() { return savedAt; }
    public void setSavedAt(LocalDateTime savedAt) { this.savedAt = savedAt; }
    public Integer getEligibilityPercentage() { return eligibilityPercentage; }
    public void setEligibilityPercentage(Integer eligibilityPercentage) { this.eligibilityPercentage = eligibilityPercentage; }
    public String getEligibilityStatus() { return eligibilityStatus; }
    public void setEligibilityStatus(String eligibilityStatus) { this.eligibilityStatus = eligibilityStatus; }
}
