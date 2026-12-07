package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Base64;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Local guard against accidental changes, not a system-wide parental control. */
final class AppManagerPin {
    private static final String PREFS = "nikai_app_manager_pin";
    private AppManagerPin() {}

    private static EditText field(Activity activity, int hint) {
        EditText view = new EditText(activity);
        view.setSingleLine(true);
        view.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        view.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        view.setHint(hint);
        return view;
    }

    private static byte[] hash(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 60000, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    static void authenticate(Activity activity, Runnable success) {
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean setup = !prefs.contains("hash");
        LinearLayout fields = new LinearLayout(activity);
        fields.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        fields.setPadding(pad, 0, pad, 0);
        EditText first = field(activity, R.string.am_pin_hint);
        EditText second = field(activity, R.string.am_pin_repeat);
        fields.addView(first);
        if (setup) fields.addView(second);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(setup ? R.string.am_pin_setup : R.string.am_pin_enter)
                .setMessage(setup ? R.string.am_pin_setup_hint : R.string.am_pin_enter_hint)
                .setView(fields)
                .setNegativeButton(android.R.string.cancel, (d,w) -> activity.finish())
                .setPositiveButton(android.R.string.ok, null).create();
        dialog.setOnCancelListener(d -> activity.finish());
        dialog.setOnShowListener(d -> {
            first.requestFocus();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                long now = System.currentTimeMillis();
                if (!setup && now < prefs.getLong("locked_until", 0L)) {
                    first.setError(activity.getString(R.string.am_pin_wait)); return;
                }
                String pin = first.getText().toString();
                if (!pin.matches("[0-9]{6}")) {
                    first.setError(activity.getString(R.string.am_pin_hint)); return;
                }
                try {
                    if (setup) {
                        if (!pin.equals(second.getText().toString())) {
                            second.setError(activity.getString(R.string.am_pin_mismatch)); return;
                        }
                        byte[] salt = new byte[16];
                        new SecureRandom().nextBytes(salt);
                        if (!prefs.edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                                .putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
                                .commit()) throw new IllegalStateException("PIN save failed");
                    } else {
                        byte[] salt = Base64.decode(prefs.getString("salt", ""), Base64.DEFAULT);
                        byte[] expected = Base64.decode(prefs.getString("hash", ""), Base64.DEFAULT);
                        if (!MessageDigest.isEqual(expected, hash(pin, salt))) {
                            int failures = prefs.getInt("failures", 0) + 1;
                            if (failures >= 5) prefs.edit().putInt("failures", 0)
                                    .putLong("locked_until", now + 30000L).commit();
                            else prefs.edit().putInt("failures", failures).commit();
                            first.setText("");
                            first.setError(activity.getString(failures >= 5 ? R.string.am_pin_wait : R.string.am_pin_wrong));
                            return;
                        }
                        prefs.edit().remove("failures").remove("locked_until").commit();
                    }
                    first.setText(""); second.setText("");
                    dialog.dismiss(); success.run();
                } catch (Exception e) {
                    Toast.makeText(activity, R.string.am_unavailable, Toast.LENGTH_LONG).show();
                }
            });
        });
        dialog.show();
    }
}
