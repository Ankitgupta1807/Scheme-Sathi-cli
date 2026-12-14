package com.schemesathi.cli.model;

/**
 * One row of the existing {@code eligibility_rules} table: a machine-evaluable condition
 * such as AGE BETWEEN [18, 100] or OCCUPATION IN ["FARMER"].
 */
public class EligibilityRule {

    private long id;
    private long schemeId;
    private String ruleGroup;
    private String attributeCode;
    private String operator;
    private String valueJson;
    private boolean mandatory;
    private boolean verified;
    private String description;

    public EligibilityRule() {
    }

    public EligibilityRule(long schemeId, String ruleGroup, String attributeCode, String operator,
                            String valueJson, boolean mandatory, boolean verified, String description) {
        this.schemeId = schemeId;
        this.ruleGroup = ruleGroup;
        this.attributeCode = attributeCode;
        this.operator = operator;
        this.valueJson = valueJson;
        this.mandatory = mandatory;
        this.verified = verified;
        this.description = description;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getSchemeId() { return schemeId; }
    public void setSchemeId(long schemeId) { this.schemeId = schemeId; }
    public String getRuleGroup() { return ruleGroup; }
    public void setRuleGroup(String ruleGroup) { this.ruleGroup = ruleGroup; }
    public String getAttributeCode() { return attributeCode; }
    public void setAttributeCode(String attributeCode) { this.attributeCode = attributeCode; }
    public String getOperator() { return operator; }
    public void setOperator(String operator) { this.operator = operator; }
    public String getValueJson() { return valueJson; }
    public void setValueJson(String valueJson) { this.valueJson = valueJson; }
    public boolean isMandatory() { return mandatory; }
    public void setMandatory(boolean mandatory) { this.mandatory = mandatory; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
