package com.schemesathi.cli.service;

import com.schemesathi.cli.dao.LookupDAO;
import com.schemesathi.cli.dao.UserDAO;
import com.schemesathi.cli.model.Option;
import com.schemesathi.cli.model.User;
import com.schemesathi.cli.util.InputValidator;

import java.sql.SQLException;
import java.util.List;

/** Profile maintenance and the option lists used by the profile questions. */
public class ProfileService {

    public static final String OCCUPATION = "OCCUPATION";
    public static final String GENDER = "GENDER";
    public static final String EDUCATION = "EDUCATION_LEVEL";

    private final UserDAO userDAO;
    private final LookupDAO lookupDAO;

    public ProfileService(UserDAO userDAO, LookupDAO lookupDAO) {
        this.userDAO = userDAO;
        this.lookupDAO = lookupDAO;
    }

    public List<Option> options(String attributeCode) throws SQLException {
        return lookupDAO.findOptions(attributeCode);
    }

    /** Saves name + profile and returns the reloaded user. */
    public User updateProfile(User changed) throws ValidationException, SQLException {
        String nameError = InputValidator.validateName(changed.getName());
        if (nameError != null) {
            throw new ValidationException(nameError);
        }
        changed.setName(changed.getName().trim());
        validateProfile(changed);
        checkCode(OCCUPATION, changed.getOccupationCode());
        checkCode(GENDER, changed.getGender());
        checkCode(EDUCATION, changed.getEducationCode());
        userDAO.updateProfile(changed);
        return userDAO.findById(changed.getId());
    }

    /** All seven CLI profile fields are mandatory (age, occupation, income, minority, gender, education, disability). */
    static void validateProfile(User u) throws ValidationException {
        if (u.getAge() == null || u.getAge() < 1 || u.getAge() > 120) {
            throw new ValidationException("Age must be between 1 and 120.");
        }
        if (u.getAnnualIncome() == null || u.getAnnualIncome() < 0) {
            throw new ValidationException("Annual family income cannot be negative.");
        }
        if (u.getAnnualIncome() > InputValidator.MAX_INCOME) {
            throw new ValidationException("Annual family income is too large.");
        }
        if (isBlank(u.getOccupationCode())) {
            throw new ValidationException("Occupation is required.");
        }
        if (isBlank(u.getGender())) {
            throw new ValidationException("Gender is required.");
        }
        if (isBlank(u.getEducationCode())) {
            throw new ValidationException("Education level is required.");
        }
        if (u.getMinority() == null) {
            throw new ValidationException("Minority community (Yes/No) is required.");
        }
        if (u.getDisability() == null) {
            throw new ValidationException("Disability (Yes/No) is required.");
        }
    }

    private void checkCode(String attribute, String code) throws ValidationException, SQLException {
        for (Option o : lookupDAO.findOptions(attribute)) {
            if (o.getCode().equals(code)) {
                return;
            }
        }
        throw new ValidationException("'" + code + "' is not a valid value for " + attribute + ".");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
