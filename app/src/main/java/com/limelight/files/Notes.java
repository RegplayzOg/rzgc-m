package com.limelight.files;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

public interface Notes {
    String read(String key);

    void write(String key, String value);

    List<String> keys();

    static Notes open(Context context, String name) {
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(name, Context.MODE_PRIVATE);
        return new Notes() {
            @Override
            public String read(String key) {
                return prefs.getString(key, null);
            }

            @Override
            public void write(String key, String value) {
                prefs.edit().putString(key, value).apply();
            }

            @Override
            public List<String> keys() {
                return new ArrayList<>(prefs.getAll().keySet());
            }
        };
    }
}
