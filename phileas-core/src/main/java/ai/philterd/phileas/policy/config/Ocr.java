/*
 *     Copyright 2026 Philterd, LLC @ https://www.philterd.ai
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.philterd.phileas.policy.config;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

import java.lang.reflect.Type;
import java.util.Map;

/**
 * The policy's {@code config.ocr}: how text that came from OCR, such as the text layer of a searchable scan, is
 * treated. It does not turn OCR on.
 */
public class Ocr {

    /** The text was not produced by OCR. The default. */
    public static final String DIGITAL = "digital";

    /** The text is OCR output, so the {@code ssn} and {@code itin} filters also accept unevenly spaced digits. */
    public static final String OCR_TEXT = "ocr";

    @SerializedName("textSource")
    @Expose
    private String textSource = DIGITAL;

    /** Where the text came from: {@link #DIGITAL} or {@link #OCR_TEXT}. */
    public String getTextSource() {
        return textSource;
    }

    /**
     * @param textSource {@link #DIGITAL} or {@link #OCR_TEXT}.
     * @throws IllegalArgumentException If it is neither.
     */
    public void setTextSource(final String textSource) {
        if (!DIGITAL.equals(textSource) && !OCR_TEXT.equals(textSource)) {
            throw new IllegalArgumentException("The ocr textSource '" + textSource
                    + "' is not valid. Valid values are digital and ocr.");
        }
        this.textSource = textSource;
    }

    /** Whether the text came from OCR. */
    public boolean isOcrText() {
        return OCR_TEXT.equals(textSource);
    }

    /**
     * Reads {@code ocr} strictly, so a misspelled setting fails to load rather than leaving detection as it is
     * without saying so: it must be an object whose only key is {@code textSource}. Values are case-sensitive.
     */
    public static class Adapter implements JsonDeserializer<Ocr>, JsonSerializer<Ocr> {

        @Override
        public Ocr deserialize(final JsonElement json, final Type typeOfT,
                               final JsonDeserializationContext context) throws JsonParseException {

            if (json == null || json.isJsonNull()) {
                return null;
            }

            if (!json.isJsonObject()) {
                throw new JsonParseException("The ocr must be an object.");
            }

            final Ocr ocr = new Ocr();

            for (final Map.Entry<String, JsonElement> entry : json.getAsJsonObject().entrySet()) {

                final JsonElement value = entry.getValue();

                if (!"textSource".equals(entry.getKey())) {
                    throw new JsonParseException("The ocr has an unknown key '" + entry.getKey()
                            + "'. The valid key is textSource.");
                }

                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                    throw new JsonParseException("The ocr textSource must be a string.");
                }

                try {
                    ocr.setTextSource(value.getAsString());
                } catch (final IllegalArgumentException e) {
                    throw new JsonParseException(e.getMessage(), e);
                }

            }

            return ocr;

        }

        @Override
        public JsonElement serialize(final Ocr ocr, final Type typeOfSrc, final JsonSerializationContext context) {
            final JsonObject object = new JsonObject();
            object.addProperty("textSource", ocr.getTextSource());
            return object;
        }

    }

}
