package com.logicveda.admitflow.rules;

import java.util.Set;

// Assumption D-10: Proposed eligibility criteria pending written confirmation from Vikas Jain.
public class EligibilityRule {
    public record EligibilityResult(boolean eligible, String reason) {}

    public EligibilityResult evaluate(String course, Set<String> completedQualifications) {
        if (course == null || completedQualifications == null) {
            return new EligibilityResult(false, "Missing course or qualification data");
        }
        return switch (course) {
            case "JEE 2-Yr (XI)", "NEET 2-Yr (XI)" -> completedQualifications.contains("CLASS_10")
                ? new EligibilityResult(true, "Eligible")
                : new EligibilityResult(false, "Requires Class 10 completion");
            case "JEE 1-Yr (XII)", "NEET 1-Yr (XII)" -> completedQualifications.contains("CLASS_11")
                ? new EligibilityResult(true, "Eligible")
                : new EligibilityResult(false, "Requires Class 11 completion");
            case "JEE Repeater" -> completedQualifications.contains("CLASS_12_PCM")
                ? new EligibilityResult(true, "Eligible")
                : new EligibilityResult(false, "Requires Class 12 with PCM");
            case "NEET Repeater" -> completedQualifications.contains("CLASS_12_PCB")
                ? new EligibilityResult(true, "Eligible")
                : new EligibilityResult(false, "Requires Class 12 with PCB");
            default -> new EligibilityResult(false, "Unknown course: " + course);
        };
    }
}
