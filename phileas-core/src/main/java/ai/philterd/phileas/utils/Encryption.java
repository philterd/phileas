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
package ai.philterd.phileas.utils;

import ai.philterd.phileas.policy.Crypto;
import ai.philterd.phileas.policy.FPE;
import com.privacylogistics.FF3Cipher;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.lang3.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Provides encryption methods.
 */
public class Encryption {

    // FF3 needs a domain of at least a million values (FF3Cipher.DOMAIN_MIN), and takes at most 56 radix-10 digits.
    private static final BigInteger FPE_MIN_DOMAIN = BigInteger.valueOf(FF3Cipher.DOMAIN_MIN);
    private static final int FPE_MAX_DIGITS = 56;

    // AES-GCM (authenticated encryption) with a fresh random nonce per value. The nonce is prepended
    // to the ciphertext so each encrypted value is self-contained and can be decrypted later.
    private static final String GCM_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_NONCE_LENGTH = 12;     // 96-bit nonce, recommended for GCM
    private static final int GCM_TAG_LENGTH_BITS = 128; // 128-bit authentication tag
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private Encryption() {
        // Access the methods in this class through the static functions.
    }

    /**
     * Encrypts a value with format-preserving encryption. Digits stay digits and ASCII letters stay letters, each letter
     * keeping its case, and every other character, such as a separator, is kept in place. The value's letters and digits
     * are read as one number, in base 10 at each digit and base 26 at each letter, which FF3 encrypts in radix 10,
     * repeating until the result is again a number that pattern can hold (cycle walking). For a value of digits and
     * separators only, this is FF3 on its digits, as before letters were supported.
     * @param fpe The FPE key and tweak.
     * @param token The value to encrypt.
     * @return The encrypted value, the same length as the token.
     * @throws FormatPreservingEncryptionException If the value cannot be encrypted: it has a letter or digit outside
     *         ASCII, or its letters and digits allow fewer than a million or more than 10^56 values.
     *         The value is not included in the message.
     */
    public static String formatPreservingEncrypt(final FPE fpe, final String token) {
        return formatPreserving(fpe, token, true);
    }

    /**
     * Encrypts a token using AES-GCM (authenticated encryption). A fresh random nonce is generated
     * for each call and prepended to the ciphertext, so encrypting the same value twice produces
     * different output (no equality leakage across the corpus) and the result carries an
     * authentication tag that detects tampering. The {@code iv} on {@link Crypto} is not used.
     * @param token The token to encrypt.
     * @param crypto The encryption {@link Crypto} key.
     * @return The Base64 encoding of {@code nonce || ciphertext || tag}.
     * @throws Exception Thrown if the token cannot be encrypted.
     */
    public static String encrypt(final String token, final Crypto crypto) throws Exception {

        final byte[] secretKey = Hex.decodeHex(crypto.getKey());

        final byte[] nonce = new byte[GCM_NONCE_LENGTH];
        SECURE_RANDOM.nextBytes(nonce);

        final Cipher cipher = Cipher.getInstance(GCM_TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(secretKey, "AES"), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce));

        final byte[] ciphertext = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));

        // Prepend the nonce so the encrypted value is self-contained: nonce || ciphertext || tag.
        final byte[] output = new byte[nonce.length + ciphertext.length];
        System.arraycopy(nonce, 0, output, 0, nonce.length);
        System.arraycopy(ciphertext, 0, output, nonce.length, ciphertext.length);

        return Base64.encodeBase64String(output);

    }

    /**
     * Decrypts a value produced by {@link #encrypt(String, Crypto)}. The nonce is read from the
     * front of the decoded bytes and the authentication tag is verified; decryption fails if the
     * value has been tampered with or the wrong key is used.
     * @param encrypted The Base64 encoding of {@code nonce || ciphertext || tag}.
     * @param crypto The encryption {@link Crypto} key.
     * @return The decrypted plain text.
     * @throws Exception Thrown if the value cannot be decrypted (including a failed authentication check).
     */
    public static String decrypt(final String encrypted, final Crypto crypto) throws Exception {

        final byte[] secretKey = Hex.decodeHex(crypto.getKey());
        final byte[] input = Base64.decodeBase64(encrypted);

        if (input.length < GCM_NONCE_LENGTH) {
            throw new IllegalArgumentException("The encrypted value is too short to contain a nonce.");
        }

        final byte[] nonce = Arrays.copyOfRange(input, 0, GCM_NONCE_LENGTH);
        final byte[] ciphertext = Arrays.copyOfRange(input, GCM_NONCE_LENGTH, input.length);

        final Cipher cipher = Cipher.getInstance(GCM_TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(secretKey, "AES"), new GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce));

        final byte[] plaintext = cipher.doFinal(ciphertext);

        return new String(plaintext, StandardCharsets.UTF_8);

    }

    /**
     * Reverses a value produced by {@link #formatPreservingEncrypt(FPE, String)}. The same key and
     * tweak used to encrypt must be provided. Characters other than letters and digits are passed
     * through unchanged, as they were during encryption.
     * @param fpe The FPE key and tweak.
     * @param encryptedToken The format-preserving-encrypted token to reverse.
     * @return The original plain text.
     * @throws FormatPreservingEncryptionException If the value cannot be decrypted.
     */
    public static String formatPreservingDecrypt(final FPE fpe, final String encryptedToken) {
        return formatPreserving(fpe, encryptedToken, false);
    }

    private static String formatPreserving(final FPE fpe, final String value, final boolean encrypt) {

        // Each letter or digit's base (10 or 26) and value, in order. Other characters stay where they are.
        final int[] bases = new int[value.length()];
        int count = 0;
        BigInteger domain = BigInteger.ONE;
        BigInteger number = BigInteger.ZERO;

        for (int i = 0; i < value.length(); i++) {
            final char c = value.charAt(i);
            if (!Character.isDigit(c) && !Character.isAlphabetic(c)) {
                continue;
            }
            final int base;
            final int digit;
            if (c >= '0' && c <= '9') {
                base = 10;
                digit = c - '0';
            } else if (c >= 'a' && c <= 'z') {
                base = 26;
                digit = c - 'a';
            } else if (c >= 'A' && c <= 'Z') {
                base = 26;
                digit = c - 'A';
            } else {
                throw new FormatPreservingEncryptionException("The value has a letter or digit outside ASCII, which "
                        + "format-preserving encryption does not support.");
            }
            bases[count++] = base;
            domain = domain.multiply(BigInteger.valueOf(base));
            number = number.multiply(BigInteger.valueOf(base)).add(BigInteger.valueOf(digit));
        }

        // FF3 needs at least a million values, and its radix-10 input is at most 56 digits.
        final int width = domain.subtract(BigInteger.ONE).toString().length();
        if (domain.compareTo(FPE_MIN_DOMAIN) < 0 || width > FPE_MAX_DIGITS) {
            throw new FormatPreservingEncryptionException("The value has too few or too many letters and digits for "
                    + "format-preserving encryption, which needs at least a million possible values and at most 10^"
                    + FPE_MAX_DIGITS + ".");
        }

        try {

            final FF3Cipher cipher = new FF3Cipher(fpe.getKey(), fpe.getTweak());

            // Cycle walking: the domain is at least a tenth of 10^width, so this repeats fewer than ten times on
            // average, and it is a permutation of the domain because FF3 is a permutation of 10^width.
            do {
                final String digits = StringUtils.leftPad(number.toString(), width, '0');
                number = new BigInteger(encrypt ? cipher.encrypt(digits) : cipher.decrypt(digits));
            } while (number.compareTo(domain) >= 0);

        } catch (final FormatPreservingEncryptionException ex) {
            throw ex;
        } catch (final Exception ex) {
            // Wrap any FF3 failure so callers can fall back for this token rather than failing the
            // whole document. The value is intentionally not included in the message.
            throw new FormatPreservingEncryptionException("The value could not be format-preserving "
                    + (encrypt ? "encrypted." : "decrypted."), ex);
        }

        // Write the number back with the same pattern of digits and letters, each letter in the case it had.
        final char[] result = value.toCharArray();
        for (int i = result.length - 1, k = count - 1; i >= 0; i--) {
            final char c = result[i];
            if (!Character.isDigit(c) && !Character.isAlphabetic(c)) {
                continue;
            }
            final BigInteger[] qr = number.divideAndRemainder(BigInteger.valueOf(bases[k--]));
            number = qr[0];
            final int digit = qr[1].intValue();
            if (c <= '9') {
                result[i] = (char) ('0' + digit);
            } else if (c <= 'Z') {
                result[i] = (char) ('A' + digit);
            } else {
                result[i] = (char) ('a' + digit);
            }
        }

        return new String(result);

    }

}
