package com.scanner.audio_graffiti.ui;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatDelegate;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.scanner.audio_graffiti.R;

/**
 * Utility helper to apply personalization dark mode, Spring Palette accent colors, and AMOLED modes cleanly across ALL activities in the app.
 */
public class ThemeUtils {

    private static final String PREFS_NAME = "personalization_prefs";

    public static void applyTheme(Activity activity) {
        if (activity == null) return;

        SharedPreferences prefs = activity.getSharedPreferences(PREFS_NAME, Activity.MODE_PRIVATE);
        int darkMode = prefs.getInt("dark_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        boolean isAmoled = prefs.getBoolean("amoled_mode", false);
        boolean isEink = prefs.getBoolean("eink_mode", false);
        String hexColor = prefs.getString("color_hex", "#F9C475"); // Default Spring Yellow Gold

        int accentColor = Color.parseColor(hexColor);

        boolean isDarkSystem = (activity.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean isDark = darkMode == AppCompatDelegate.MODE_NIGHT_YES || (darkMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM && isDarkSystem);

        View rootView = activity.findViewById(android.R.id.content);
        if (rootView == null) return;

        if (isEink) {
            rootView.setBackgroundColor(Color.WHITE);
            styleViewGroup(rootView, Color.WHITE, Color.parseColor("#E0E0E0"), Color.BLACK, Color.DKGRAY, accentColor);
        } else if (isAmoled && isDark) {
            rootView.setBackgroundColor(Color.BLACK); // Pitch Black for AMOLED
            styleViewGroup(rootView, Color.BLACK, Color.parseColor("#121212"), Color.WHITE, Color.parseColor("#B0B0B0"), accentColor);
        } else if (isDark) {
            rootView.setBackgroundColor(Color.parseColor("#121212")); // Dark Charcoal
            styleViewGroup(rootView, Color.parseColor("#121212"), Color.parseColor("#1E1E24"), Color.WHITE, Color.parseColor("#A0A0A0"), accentColor);
        } else {
            // Light Mode: Clean light background, preserve original card and text contrast with Spring Accent Color
            rootView.setBackgroundColor(Color.parseColor("#FAFAFC"));
            styleViewGroup(rootView, Color.parseColor("#FAFAFC"), Color.parseColor("#F1F2F6"), Color.parseColor("#121212"), Color.parseColor("#757575"), accentColor);
        }
    }

    private static void styleViewGroup(View view, int bgColor, int cardBgColor, int textColor, int subtextColor, int accentColor) {
        if (view == null) return;

        if (view instanceof ScrollView) {
            view.setBackgroundColor(bgColor);
        } else if (view instanceof ViewGroup && !(view instanceof MaterialCardView) && !(view instanceof Button)) {
            if (view.getBackground() != null && view.getId() != R.id.main) {
                view.setBackgroundColor(bgColor);
            }
        }

        if (view instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) view;
            int id = card.getId();

            // Accent FABs, Record Buttons, Avatar rings, and Submit Highlights take the active Spring Color!
            if (id == R.id.campus_record || id == R.id.btn_dev_sim || id == R.id.btn_settings
                    || id == R.id.btn_play_drop || id == R.id.btn_mode_light || id == R.id.badge_color_swatch) {
                card.setCardBackgroundColor(accentColor);
            } else if (id != R.id.back_button_card && id != R.id.edit_avatar_badge && id != R.id.btn_mode_system && id != R.id.btn_mode_dark) {
                card.setCardBackgroundColor(cardBgColor);
            }
        } else if (view instanceof MaterialButton) {
            MaterialButton btn = (MaterialButton) view;
            int id = btn.getId();

            // Primary action buttons (SUBMIT REPORT, POST VOICE DROP, LOGIN, REGISTER, etc) use active Accent Color!
            if (id == R.id.submitReport_button || id == R.id.btn_send_recording || id == R.id.btn_record_comment) {
                btn.setBackgroundTintList(ColorStateList.valueOf(accentColor));
            }
        } else if (view instanceof EditText) {
            EditText et = (EditText) view;
            et.setTextColor(textColor);
            et.setHintTextColor(subtextColor);
        } else if (view instanceof TextView) {
            TextView tv = (TextView) view;
            if (tv.getId() != R.id.deleteAccount_textLink) {
                tv.setTextColor(textColor);
            }
        }

        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                styleViewGroup(vg.getChildAt(i), bgColor, cardBgColor, textColor, subtextColor, accentColor);
            }
        }
    }
}
