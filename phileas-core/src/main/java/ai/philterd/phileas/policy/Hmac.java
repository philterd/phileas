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
package ai.philterd.phileas.policy;

import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

/**
 * The key of the {@code HMAC_SHA256_REPLACE} strategy, which replaces a value with the HMAC-SHA256 of its normalized
 * form. The key is used as the UTF-8 bytes of its text.
 */
public class Hmac {

    @SerializedName("key")
    @Expose
    private String key;

    /**
     * Empty constructor needed for serialization.
     */
    public Hmac() {

    }

    public Hmac(final String key) {
        this.key = key;
    }

    /**
     * The HMAC key, resolving {@code env:NAME} to the environment variable when {@link PolicyEnvironment} allows it.
     * @throws InvalidPolicyEnvironmentException if the policy may not name the variable.
     */
    public String getKey() {
        return PolicyEnvironment.resolve("hmac key", key);
    }

    /**
     * The key as written in the policy, without resolving {@code env:NAME}.
     */
    public String getKeyAsWritten() {
        return key;
    }

    public void setKey(final String key) {
        this.key = key;
    }

}
