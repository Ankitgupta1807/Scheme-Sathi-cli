package com.schemesathi.cli.model;

import java.util.ArrayList;
import java.util.List;

/**
 * A row of {@code users} joined with its {@code user_profiles} row (1:1, may be absent for
 * accounts created on the website). Nullable profile fields use wrapper types so "not
 * provided" (SQL NULL) is different from 0 / false.
 * The password hash is held only while signing in and is never printed.
 */
public class User {

    // users
    private long id;
    private String name;
    private String email;           // used as the CLI "username"
    private String passwordHash;
    private String role;
    private boolean active;

    // user_profiles
    private boolean profileExists;
    private Integer age;
    private String gender;          // FEMALE / MALE / OTHER
    private String occupationCode;  // attribute_options (OCCUPATION)
    private String educationCode;   // attribute_options (EDUCATION_LEVEL)
    private Double annualIncome;
    private Boolean minority;
    private Boolean disability;

    // optional fields that only the website collects; used when present
    private String stateCode;
    private String socialCategoryCode;
    private String areaType;
    private String employmentCode;
    private Boolean bpl;

    /** Profile fields the CLI requires for eligibility; returns the labels of those still missing. */
    public List<String> missingRequiredProfileFields() {
        List<String> missing = new ArrayList<>();
        if (age == null) missing.add("Age");
        if (occupationCode == null) missing.add("Occupation");
        if (annualIncome == null) missing.add("Annual family income");
        if (minority == null) missing.add("Minority community");
        if (gender == null) missing.add("Gender");
        if (educationCode == null) missing.add("Education level");
        if (disability == null) missing.add("Disability");
        return missing;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public boolean isProfileExists() { return profileExists; }
    public void setProfileExists(boolean profileExists) { this.profileExists = profileExists; }
    public Integer getAge() { return age; }
    public void setAge(Integer age) { this.age = age; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getOccupationCode() { return occupationCode; }
    public void setOccupationCode(String occupationCode) { this.occupationCode = occupationCode; }
    public String getEducationCode() { return educationCode; }
    public void setEducationCode(String educationCode) { this.educationCode = educationCode; }
    public Double getAnnualIncome() { return annualIncome; }
    public void setAnnualIncome(Double annualIncome) { this.annualIncome = annualIncome; }
    public Boolean getMinority() { return minority; }
    public void setMinority(Boolean minority) { this.minority = minority; }
    public Boolean getDisability() { return disability; }
    public void setDisability(Boolean disability) { this.disability = disability; }
    public String getStateCode() { return stateCode; }
    public void setStateCode(String stateCode) { this.stateCode = stateCode; }
    public String getSocialCategoryCode() { return socialCategoryCode; }
    public void setSocialCategoryCode(String socialCategoryCode) { this.socialCategoryCode = socialCategoryCode; }
    public String getAreaType() { return areaType; }
    public void setAreaType(String areaType) { this.areaType = areaType; }
    public String getEmploymentCode() { return employmentCode; }
    public void setEmploymentCode(String employmentCode) { this.employmentCode = employmentCode; }
    public Boolean getBpl() { return bpl; }
    public void setBpl(Boolean bpl) { this.bpl = bpl; }
}