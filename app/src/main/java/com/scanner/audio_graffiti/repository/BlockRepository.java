package com.scanner.audio_graffiti.repository;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

/**
 * Repository to persist blocked accounts permanently in SharedPreferences.
 * Used by Privacy & Safety settings and CampusMapActivity to automatically filter out blocked users' voice drops.
 */
public class BlockRepository {

    private static final String PREFS_NAME = "privacy_prefs";
    private static final String KEY_BLOCKED_SET = "blocked_accounts_set";

    public static Set<String> getBlockedUsers(Context context) {
        if (context == null) return new HashSet<>();
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return new HashSet<>(prefs.getStringSet(KEY_BLOCKED_SET, new HashSet<>()));
    }

    public static void blockUser(Context context, String username) {
        if (context == null || username == null) return;
        Set<String> blocked = getBlockedUsers(context);
        String formatted = username.startsWith("@") ? username : "@" + username;
        blocked.add(formatted);
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_BLOCKED_SET, blocked).apply();
    }

    public static void unblockUser(Context context, String username) {
        if (context == null || username == null) return;
        Set<String> blocked = getBlockedUsers(context);
        String formatted = username.startsWith("@") ? username : "@" + username;
        blocked.remove(formatted);
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY_BLOCKED_SET, blocked).apply();
    }

    public static boolean isUserBlocked(Context context, String username) {
        if (context == null || username == null) return false;
        Set<String> blocked = getBlockedUsers(context);
        String formatted = username.startsWith("@") ? username : "@" + username;
        return blocked.contains(formatted);
    }
}
