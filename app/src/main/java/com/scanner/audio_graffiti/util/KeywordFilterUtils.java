package com.scanner.audio_graffiti.util;

import android.text.TextUtils;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Utility to scan and filter inappropriate keywords in voice drop titles, descriptions, and comments before saving to Cloud Firestore.
 * Satisfies CEN 4360 Automated Keywords Filter requirements.
 */
public class KeywordFilterUtils {

    private static final Set<String> BLOCKED_KEYWORDS = new HashSet<>(Arrays.asList(
            "hate", "spam", "scam", "idiot", "stupid", "abuse", "harass",
            "threat", "violence", "racist", "bitch", "bastard", "crap",
            "nude", "porn", "kill", "die", "attack", "bomb"
    ));

    public static boolean containsInappropriateContent(String text) {
        if (TextUtils.isEmpty(text)) return false;
        String lower = text.toLowerCase();
        for (String word : BLOCKED_KEYWORDS) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }

    public static String sanitizeText(String text) {
        if (TextUtils.isEmpty(text)) return text;
        String sanitized = text;
        for (String word : BLOCKED_KEYWORDS) {
            String asterisks = new String(new char[word.length()]).replace("\0", "*");
            sanitized = sanitized.replaceAll("(?i)" + word, asterisks);
        }
        return sanitized;
    }
}
