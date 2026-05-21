package xyz.mej.apps.dto;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Represents the result of a validation operation.
 * Contains any validation errors that occurred.
 */
public class ValidationResult {
    private Map<String, String> errors = new HashMap<>();

    /**
     * Add a validation error for a specific field.
     * 
     * @param field The field that failed validation
     * @param message The error message
     */
    public void addError(String field, String message) {
        errors.put(field, message);
    }

    /**
     * Check if the validation passed.
     * 
     * @return true if no errors occurred, false otherwise
     */
    public boolean isValid() {
        return errors.isEmpty();
    }

    /**
     * Get all validation errors.
     * 
     * @return An unmodifiable map of field names to error messages
     */
    public Map<String, String> getErrors() {
        return Collections.unmodifiableMap(errors);
    }
}