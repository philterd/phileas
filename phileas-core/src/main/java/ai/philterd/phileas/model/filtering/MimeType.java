/*
 *     Copyright 2025 Philterd, LLC @ https://www.philterd.ai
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
package ai.philterd.phileas.model.filtering;

/**
 * A mime type
 */
public enum MimeType {

    /**
     * text/plain
     */
    TEXT_PLAIN("text/plain"),

    /**
     * text/html
     */
    TEXT_HTML("text/html"),

    /**
     * text/csv
     */
    TEXT_CSV("text/csv"),

    /**
     * application/rtf (.rtf)
     */
    APPLICATION_RTF("application/rtf"),

    /**
     * application/pdf
     */
    APPLICATION_PDF("application/pdf"),

    /**
     * image/jpeg
     */
    IMAGE_JPEG("image/jpeg"),

    /**
     * application/vnd.openxmlformats-officedocument.wordprocessingml.document (.docx)
     */
    APPLICATION_DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),

    /**
     * application/vnd.openxmlformats-officedocument.spreadsheetml.sheet (.xlsx)
     */
    APPLICATION_XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),

    /**
     * message/rfc822 (.eml)
     */
    MESSAGE_RFC822("message/rfc822"),

    /**
     * application/vnd.ms-outlook (.msg), redacted to message/rfc822
     */
    APPLICATION_VND_MS_OUTLOOK("application/vnd.ms-outlook");

    private final String value;

    MimeType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }

}
