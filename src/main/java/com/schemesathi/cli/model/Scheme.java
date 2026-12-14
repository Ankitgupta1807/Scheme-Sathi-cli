package com.schemesathi.cli.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A row of {@code schemes} with its category name. The detail lists (benefits, criteria,
 * documents) are filled only by SchemeDAO.findDetailsById for the "Scheme Details" screen.
 */
public class Scheme {

    private long id;
    private String name;
    private String shortName;
    private String categoryName;
    private String departmentName;
    private String level;
    private String shortDescription;
    private String detailedDescription;
    private String benefitsText;
    private String eligibilityText;
    private String applicationUrl;
    private String portalName;
    private String deadlineText;
    private boolean verified;

    private final List<String> benefits = new ArrayList<>();
    private final List<String> eligibilityCriteria = new ArrayList<>();
    private final List<String> requiredDocuments = new ArrayList<>();

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }
    public String getCategoryName() { return categoryName; }
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }
    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String departmentName) { this.departmentName = departmentName; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getShortDescription() { return shortDescription; }
    public void setShortDescription(String shortDescription) { this.shortDescription = shortDescription; }
    public String getDetailedDescription() { return detailedDescription; }
    public void setDetailedDescription(String detailedDescription) { this.detailedDescription = detailedDescription; }
    public String getBenefitsText() { return benefitsText; }
    public void setBenefitsText(String benefitsText) { this.benefitsText = benefitsText; }
    public String getEligibilityText() { return eligibilityText; }
    public void setEligibilityText(String eligibilityText) { this.eligibilityText = eligibilityText; }
    public String getApplicationUrl() { return applicationUrl; }
    public void setApplicationUrl(String applicationUrl) { this.applicationUrl = applicationUrl; }
    public String getPortalName() { return portalName; }
    public void setPortalName(String portalName) { this.portalName = portalName; }
    public String getDeadlineText() { return deadlineText; }
    public void setDeadlineText(String deadlineText) { this.deadlineText = deadlineText; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public List<String> getBenefits() { return benefits; }
    public List<String> getEligibilityCriteria() { return eligibilityCriteria; }
    public List<String> getRequiredDocuments() { return requiredDocuments; }
}
