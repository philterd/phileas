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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

public class EncryptionTest {

    private static final Logger LOGGER = LogManager.getLogger(EncryptionTest.class);

    private static final String KEY = "9EE7A356FDFE43F069500B0086758346E66D8583E0CE1CFCA04E50F67ECCE5D1";
    private static final String IV = "B674D3B8F1C025AEFF8F6D5FA1AEAD3A";

    @Test
    public void formatPreservingEncryption1() {

        // Test from https://csrc.nist.gov/csrc/media/projects/cryptographic-standards-and-guidelines/documents/examples/ff3samples.pdf
        // Also done in the library: https://github.com/mysto/java-fpe/blob/main/src/test/java/com/privacylogistics/FF3CipherTest.java
        
        final String plainText = "890121234567890000";
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String encrypted = Encryption.formatPreservingEncrypt(fpe, plainText);

        Assertions.assertEquals("750918814058654607", encrypted);

    }

    @Test
    public void formatPreservingEncryption2() {

        // Test from https://csrc.nist.gov/csrc/media/projects/cryptographic-standards-and-guidelines/documents/examples/ff3samples.pdf
        // Also done in the library: https://github.com/mysto/java-fpe/blob/main/src/test/java/com/privacylogistics/FF3CipherTest.java

        final String plainText = "890121234567890000";
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "9A768A92F60E12D8");
        final String encrypted = Encryption.formatPreservingEncrypt(fpe, plainText);

        Assertions.assertEquals("018989839189395384", encrypted);

    }

    @Test
    public void formatPreservingEncryption3() {

        // Test from https://csrc.nist.gov/csrc/media/projects/cryptographic-standards-and-guidelines/documents/examples/ff3samples.pdf
        // Also done in the library: https://github.com/mysto/java-fpe/blob/main/src/test/java/com/privacylogistics/FF3CipherTest.java

        final String plainText = "89012123456789000000789000000";
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String encrypted = Encryption.formatPreservingEncrypt(fpe, plainText);

        Assertions.assertEquals("48598367162252569629397416226", encrypted);

    }

    @Test
    public void formatPreservingEncryptionRejectsShortInput() {

        // FF3 cannot encrypt content shorter than its minimum supported length.
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");

        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingEncrypt(fpe, "12345"));

    }

    @Test
    public void formatPreservingEncryptionRejectsLongInput() {

        // FF3 cannot encrypt content longer than its maximum supported length.
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String tooLong = "1".repeat(57);

        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingEncrypt(fpe, tooLong));

    }

    @Test
    public void encryptDecryptRoundTrips() throws Exception {

        final Crypto crypto = new Crypto(KEY, IV);
        final String token = "346596542547526";

        final String encrypted = Encryption.encrypt(token, crypto);
        LOGGER.info("Encrypted '{}' is '{}'", token, encrypted);

        Assertions.assertEquals(token, Encryption.decrypt(encrypted, crypto));

    }

    @Test
    public void encryptionIsNonDeterministic() throws Exception {

        // A fresh random nonce per call means the same plaintext encrypts to different ciphertext,
        // so identical values do not produce identical redactions across the corpus.
        final Crypto crypto = new Crypto(KEY, IV);
        final String token = "346596542547526";

        Assertions.assertNotEquals(Encryption.encrypt(token, crypto), Encryption.encrypt(token, crypto));

    }

    @Test
    public void decryptRejectsTamperedCiphertext() throws Exception {

        final Crypto crypto = new Crypto(KEY, IV);
        final String encrypted = Encryption.encrypt("sensitive-value", crypto);

        // Flip the last byte (part of the GCM authentication tag); decryption must fail.
        final byte[] raw = Base64.decodeBase64(encrypted);
        raw[raw.length - 1] ^= 0x01;
        final String tampered = Base64.encodeBase64String(raw);

        Assertions.assertThrows(Exception.class, () -> Encryption.decrypt(tampered, crypto));

    }

    // ----- formatPreservingDecrypt -----

    @Test
    public void formatPreservingDecryption1() {

        // Inverse of formatPreservingEncryption1 using the same NIST test vector.
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String decrypted = Encryption.formatPreservingDecrypt(fpe, "750918814058654607");

        Assertions.assertEquals("890121234567890000", decrypted);

    }

    @Test
    public void formatPreservingDecryption2() {

        // Inverse of formatPreservingEncryption2 using the same NIST test vector.
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "9A768A92F60E12D8");
        final String decrypted = Encryption.formatPreservingDecrypt(fpe, "018989839189395384");

        Assertions.assertEquals("890121234567890000", decrypted);

    }

    @Test
    public void formatPreservingDecryption3() {

        // Inverse of formatPreservingEncryption3 using the same NIST test vector.
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String decrypted = Encryption.formatPreservingDecrypt(fpe, "48598367162252569629397416226");

        Assertions.assertEquals("89012123456789000000789000000", decrypted);

    }

    @Test
    public void formatPreservingDecryptRoundTrips() {

        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String plainText = "890121234567890000";

        Assertions.assertEquals(plainText,
                Encryption.formatPreservingDecrypt(fpe, Encryption.formatPreservingEncrypt(fpe, plainText)));

    }

    @Test
    public void formatPreservingDecryptPreservesStructuralCharacters() {

        // Non-alphanumeric characters (the dashes in an SSN) are structural and must pass through
        // unchanged; only the digit positions are encrypted and then decrypted.
        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String plainText = "123-45-6789";

        final String encrypted = Encryption.formatPreservingEncrypt(fpe, plainText);
        Assertions.assertEquals("123-45-6789".length(), encrypted.length());
        Assertions.assertEquals('-', encrypted.charAt(3));
        Assertions.assertEquals('-', encrypted.charAt(6));

        Assertions.assertEquals(plainText, Encryption.formatPreservingDecrypt(fpe, encrypted));

    }

    @Test
    public void formatPreservingDecryptRejectsShortInput() {

        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");

        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingDecrypt(fpe, "12345"));

    }

    @Test
    public void formatPreservingDecryptRejectsLongInput() {

        final FPE fpe = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");
        final String tooLong = "1".repeat(57);

        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingDecrypt(fpe, tooLong));

    }

    private static final FPE LETTERS_FPE = new FPE("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");

    @Test
    public void formatPreservingEncryptionGivesValuesThatDifferInTheirLettersDifferentReplacements() {

        final List<String> values = List.of("AB1234567", "CD1234567", "XY1234567", "Zz1234567");
        final Set<String> encrypted = values.stream()
                .map(value -> Encryption.formatPreservingEncrypt(LETTERS_FPE, value)).collect(Collectors.toSet());
        Assertions.assertEquals(values.size(), encrypted.size(), encrypted.toString());

        Assertions.assertNotEquals(Encryption.formatPreservingEncrypt(LETTERS_FPE, "GB82WEST12345698765432"),
                Encryption.formatPreservingEncrypt(LETTERS_FPE, "GB82EAST12345698765432"));
        Assertions.assertNotEquals(Encryption.formatPreservingEncrypt(LETTERS_FPE, "Avery Example"),
                Encryption.formatPreservingEncrypt(LETTERS_FPE, "Jordan Sample"));

    }

    @Test
    public void formatPreservingEncryptionKeepsEachCharactersKindCaseAndPosition() {

        for (final String value : List.of("AB1234567", "Zz1234567", "GB82WEST12345698765432", "Avery Example",
                "O'Neil-Smith Jr.", "1HGCM82633A004352", "a1-B2-c3-D4")) {

            final String encrypted = Encryption.formatPreservingEncrypt(LETTERS_FPE, value);
            Assertions.assertEquals(value.length(), encrypted.length(), value);

            for (int i = 0; i < value.length(); i++) {
                final char p = value.charAt(i);
                final char e = encrypted.charAt(i);
                if (Character.isDigit(p)) {
                    Assertions.assertTrue(e >= '0' && e <= '9', value + " -> " + encrypted);
                } else if (Character.isUpperCase(p)) {
                    Assertions.assertTrue(e >= 'A' && e <= 'Z', value + " -> " + encrypted);
                } else if (Character.isLowerCase(p)) {
                    Assertions.assertTrue(e >= 'a' && e <= 'z', value + " -> " + encrypted);
                } else {
                    Assertions.assertEquals(p, e, value + " -> " + encrypted);
                }
            }

            Assertions.assertNotEquals(value, encrypted);

        }

    }

    @Test
    public void formatPreservingDecryptionRestoresLettersDigitsAndBoth() {

        final Random random = new Random(577);
        final String alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ-. ";
        final Set<String> encrypted = new HashSet<>();
        final Set<String> values = new HashSet<>();

        for (int i = 0; i < 3000; i++) {
            final StringBuilder value = new StringBuilder();
            final int length = 6 + random.nextInt(30);
            for (int j = 0; j < length; j++) {
                value.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            if (!values.add(value.toString())) {
                continue;
            }
            final String result;
            try {
                result = Encryption.formatPreservingEncrypt(LETTERS_FPE, value.toString());
            } catch (final FormatPreservingEncryptionException e) {
                continue;
            }
            Assertions.assertEquals(value.toString(), Encryption.formatPreservingDecrypt(LETTERS_FPE, result));
            Assertions.assertTrue(encrypted.add(result), "two values encrypted to " + result);
        }

        Assertions.assertTrue(encrypted.size() > 2500, String.valueOf(encrypted.size()));

        for (final String value : List.of("AB1234567", "Avery Example", "123-45-6789", "abcdefgh", "ABCDEFGH")) {
            Assertions.assertEquals(value, Encryption.formatPreservingDecrypt(LETTERS_FPE,
                    Encryption.formatPreservingEncrypt(LETTERS_FPE, value)));
        }

    }

    @Test
    public void formatPreservingEncryptionOfDigitsIsFf3OnTheDigits() throws Exception {

        // Values of digits and separators get the replacements they got before letters were supported, so existing
        // replacements can still be decrypted.
        final Random random = new Random(60);
        final FF3Cipher cipher = new FF3Cipher("EF4359D8D580AA4F7F036D6F04FC6A94", "D8E7920AFA330A73");

        for (int i = 0; i < 500; i++) {
            final StringBuilder value = new StringBuilder();
            final StringBuilder digits = new StringBuilder();
            final int length = 6 + random.nextInt(51);
            for (int j = 0; j < length; j++) {
                final char digit = (char) ('0' + random.nextInt(10));
                value.append(digit);
                digits.append(digit);
                if (random.nextInt(4) == 0) {
                    value.append("-. /()".charAt(random.nextInt(6)));
                }
            }
            final String expectedDigits = cipher.encrypt(digits.toString());
            final StringBuilder expected = new StringBuilder();
            for (int j = 0, k = 0; j < value.length(); j++) {
                expected.append(Character.isDigit(value.charAt(j)) ? expectedDigits.charAt(k++) : value.charAt(j));
            }
            Assertions.assertEquals(expected.toString(), Encryption.formatPreservingEncrypt(LETTERS_FPE, value.toString()));
        }

    }

    @Test
    public void formatPreservingEncryptionNeedsAMillionToTenToThe56Values() {

        // 26 * 26 * 1,000 is fewer than a million values; 26 * 26 * 10,000 is enough.
        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingEncrypt(LETTERS_FPE, "AB123"));
        Assertions.assertEquals(6, Encryption.formatPreservingEncrypt(LETTERS_FPE, "AB1234").length());

        // Five letters are 11,881,376 values, four are 456,976.
        Assertions.assertEquals(5, Encryption.formatPreservingEncrypt(LETTERS_FPE, "Avery").length());
        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingEncrypt(LETTERS_FPE, "Jo-An"));

        // 26^39 is below 10^56, 26^40 above it.
        Assertions.assertEquals(39, Encryption.formatPreservingEncrypt(LETTERS_FPE, "a".repeat(39)).length());
        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingEncrypt(LETTERS_FPE, "a".repeat(40)));
        Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingDecrypt(LETTERS_FPE, "a".repeat(40)));

    }

    @Test
    public void formatPreservingEncryptionRefusesLettersOutsideAscii() {

        final FormatPreservingEncryptionException e = Assertions.assertThrows(FormatPreservingEncryptionException.class,
                () -> Encryption.formatPreservingEncrypt(LETTERS_FPE, "Zoë Example"));
        Assertions.assertFalse(e.getMessage().contains("Zo"), e.getMessage());

    }

}
