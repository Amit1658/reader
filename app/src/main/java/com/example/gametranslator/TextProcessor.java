package com.example.gametranslator;

import android.content.Context;
import org.json.JSONObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public class TextProcessor {
    private final Map<String, String> customDict = new HashMap<>();

    public TextProcessor(Context context) {
        loadDictionary(context);
    }

    private void loadDictionary(Context context) {
        try {
            InputStream is = context.getAssets().open("custom_dictionary.json");
            int size = is.available();
            byte[] buffer = new byte[size];
            is.read(buffer);
            is.close();
            String json = new String(buffer, StandardCharsets.UTF_8);
            JSONObject obj = new JSONObject(json).getJSONObject("preserve_words");
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                customDict.put(key, obj.getString(key));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public String cleanText(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        String cleaned = rawText.replaceAll("[#\\[\\]\\(\\)\\{\\}\\*~_]", "");
        cleaned = cleaned.replaceAll("\\.{2,}", " ");
        return cleaned.replaceAll("\\s+", " ").trim();
    }

    public String applyCustomRulesBeforeTranslation(String text) {
        String processed = text;
        for (Map.Entry<String, String> entry : customDict.entrySet()) {
            processed = processed.replaceAll("\\b" + entry.getKey() + "\\b", "KEEP_" + entry.getKey() + "_END");
        }
        return processed;
    }

    public String restoreCustomWordsAfterTranslation(String translatedText) {
        String finalResult = translatedText;
        for (Map.Entry<String, String> entry : customDict.entrySet()) {
            finalResult = finalResult.replace("KEEP_" + entry.getKey() + "_END", entry.getValue());
            finalResult = finalResult.replace("keep_" + entry.getKey().toLowerCase() + "_end", entry.getValue());
        }
        return finalResult;
    }
}
