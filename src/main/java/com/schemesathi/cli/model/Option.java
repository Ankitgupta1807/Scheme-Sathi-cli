package com.schemesathi.cli.model;

/** One allowed value of an eligibility attribute, from the existing {@code attribute_options} table. */
public class Option {

    private final String code;
    private final String label;

    public Option(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String getCode() { return code; }
    public String getLabel() { return label; }
}
