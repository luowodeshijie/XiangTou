package com.shengqiong.glow;

import android.content.Context;

public final class ComplianceConfig {

    public static final String PRIVACY_VERSION = "1.3.0";
    public static final int PRIVACY_VERSION_CODE = 3;
    public static final String PRIVACY_CONSENT_KEY = "privacy_consent_version";
    public static final String PRIVACY_ASSET = "privacy_policy.txt";
    public static final String TERMS_ASSET = "user_agreement.txt";
    public static final String DATA_ASSET = "personal_data_list.txt";

    private ComplianceConfig() {
    }

    public static boolean hasPrivacyConsent(Context context) {
        return context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getInt(PRIVACY_CONSENT_KEY, 0) >= PRIVACY_VERSION_CODE;
    }

    public static void markPrivacyConsent(Context context) {
        context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .edit().putInt(PRIVACY_CONSENT_KEY, PRIVACY_VERSION_CODE).commit();
    }
}
