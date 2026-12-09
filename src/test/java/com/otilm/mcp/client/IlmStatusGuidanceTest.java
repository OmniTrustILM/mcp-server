package com.otilm.mcp.client;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class IlmStatusGuidanceTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|',
            value = {
                    "400|check the parameters",
                    "401|sign in again",
                    "403|lacks permission",
                    "404|search or list tool",
                    "409|same name",
                    "412|changed since it was read",
                    "422|check the values",
                    "429|wait and retry",
                    "500|retry later",
                    "503|retry later",
                    "418|Check the request"})
    void eachStatusSaysWhatToDo(int status, String advice) {
        assertThat(IlmStatusGuidance.of(status)).contains(advice);
    }
}
