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
package ai.philterd.phileas.filters;

import ai.philterd.phileas.model.filtering.Span;
import ai.philterd.phileas.services.filters.regex.MacAddressFilter;
import ai.philterd.phileas.services.strategies.rules.MacAddressFilterStrategy;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * MAC addresses in the Cisco form, without separators, and as EUI-64 identifiers.
 */
public class MacAddressFormsTest extends AbstractFilterTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "device MAC 001a.2b3c.4d5e on port 3                | 001a.2b3c.4d5e",
            "device MAC 001A2B3C4D5E on port 3                  | 001A2B3C4D5E",
            "device MAC 00:1A:2B:FF:FE:3C:4D:5E on port 3       | 00:1A:2B:FF:FE:3C:4D:5E",
            "device MAC 00-1A-2B-FF-FE-3C-4D-5E on port 3       | 00-1A-2B-FF-FE-3C-4D-5E",
            "device MAC 00:1A:2B:3C:4D:5E on port 3             | 00:1A:2B:3C:4D:5E",
            "the network switch saw 001a.2b3c.4d5e.             | 001a.2b3c.4d5e",
            "network adapter 001a2b3c4d5e                       | 001a2b3c4d5e",
    })
    void addressIsDetectedWhole(final String input, final String expected) throws Exception {

        final List<String> texts = filter(input).stream().map(Span::getText).toList();

        Assertions.assertEquals(List.of(expected), texts);

    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "hash 001A2B3C4D5E stored",
            "version 1.2.3 released",
            "color #001a2b used",
            "the years 2019.2020.2021 were busy",
            "build 001a.2b3c.4d5e shipped",
            "device MAC 001a.2b3c.4d5e.6f70 on port 3",
            "device MAC v001a.2b3c.4d5e on port 3",
            "device MAC 001a.2b3c.4d5e9 on port 3",
            "device MAC 001A2B3C4D5E6F on port 3",
            "device MAC #001A2B3C4D5E on port 3",
            "device MAC 00:1A:2B:3C:4D:5E:6F on port 3",
            "device MAC 00:1A:2B:3C:4D:5E:6F:70:81 on port 3",
            "device MAC 11:00:1A:2B:FF:FE:3C:4D:5E on port 3",
    })
    void notDetected(final String input) throws Exception {

        Assertions.assertEquals(List.of(), filter(input));

    }

    // Both forms in one text are each detected.
    @Test
    void eachAddressIsASpan() throws Exception {

        final List<String> texts = filter("mac 00:1A:2B:3C:4D:5E, then 001a.2b3c.4d5e").stream()
                .map(Span::getText).toList();

        Assertions.assertEquals(List.of("00:1A:2B:3C:4D:5E", "001a.2b3c.4d5e"), texts);

    }

    private List<Span> filter(final String input) throws Exception {

        final FilterConfiguration filterConfiguration = new FilterConfiguration.FilterConfigurationBuilder()
                .withStrategies(List.of(new MacAddressFilterStrategy()))
                .withWindowSize(5)
                .build();

        final MacAddressFilter filter = new MacAddressFilter(filterConfiguration);

        return filter.filter(contextService, getPolicy(), "context", PIECE, input).getSpans();

    }

}
