package com.otilm.mcp.service;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.otilm.mcp.IlmTestSupport;
import com.otilm.mcp.client.ConfigurationApiClient;
import com.otilm.mcp.client.IlmApiClient;
import com.otilm.mcp.tool.SigningConfigurationTool;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.noContent;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.patch;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;

@WireMockTest
class SigningConfigurationTest {
    static final String PROFILE = "00000000-0000-4000-8000-000000000911";
    static final String CERTIFICATE = "00000000-0000-4000-8000-000000000912";
    static final String CONNECTOR = "00000000-0000-4000-8000-000000000913";
    static final String TSP = "00000000-0000-4000-8000-000000000914";
    static final String BASE = "/v1/signingProfiles";
    static final String SIGNED_LEVEL = "\"level\":\"signed\"";
    static final String TIMESTAMPED_LEVEL = "\"level\":\"timestamped\",\"timestampSource\":{\"type\":\"internal\",\"signingProfile\":{\"uuid\":\""
            + TSP + "\"}}";
    static final String NO_FORMATTING_ATTRIBUTES = formattingAttributes("[]", "[]");
    private SigningConfigurationTool tool;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        tool = new SigningConfigurationTool(new SigningConfigurationServiceImpl(
                new ConfigurationApiClient(IlmApiClient.restClientBuilder(wm.getHttpBaseUrl()).build()),
                new PlatformVersionCheck(IlmTestSupport.client(wm))));
        IlmTestSupport.stubIlmVersion("2.21.0");
        stubFor(get(urlEqualTo("/v1/attributes/custom/resources/signingProfiles")).willReturn(okJson("[]")));
        stubFor(get(urlEqualTo(BASE + "/certificates/" + CERTIFICATE + "/signatureAttributes"))
                .willReturn(okJson("[]")));
        stubFor(get(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson("{\"uuid\":\"" + PROFILE
                        + "\",\"name\":\"profile\",\"description\":\"old\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificate\":{\"uuid\":\""
                        + CERTIFICATE
                        + "\"},\"signingOperationAttributes\":[]},\"workflow\":{\"type\":\"raw_signing\"},\"customAttributes\":[]}")));
    }

    @Test
    void createAndUpdateSigningProfilePreserveReadableConfigurationAndReportVersion() {
        stubFor(post(urlEqualTo(BASE))
                .willReturn(okJson("{\"uuid\":\"" + PROFILE
                        + "\",\"version\":1,\"attributes\":[{\"data\":\"SENTINEL_SECRET\"}]}")));
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson("{\"uuid\":\"" + PROFILE + "\",\"version\":2}")));
        assertThat(tool
                .createSigningProfile(
                        "{\"name\":\"profile\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificateUuid\":\""
                                + CERTIFICATE + "\"},\"workflow\":{\"type\":\"raw_signing\"}}"))
                .contains(PROFILE, "1")
                .doesNotContain("SENTINEL_SECRET");
        verify(postRequestedFor(urlEqualTo(BASE))
                .withRequestBody(matchingJsonPath("$.signingScheme.signingOperationAttributes", equalToJson("[]"))));
        assertThat(tool.updateSigningProfile(PROFILE, "{\"description\":\"updated\"}")).contains(PROFILE, "2");
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(matchingJsonPath("$.name", equalTo("profile")))
                .withRequestBody(matchingJsonPath("$.signingScheme.certificateUuid", equalTo(CERTIFICATE))));
    }

    @Test
    void partialRecordPolicyPreservesDisabledRecordingAndOtherPolicySettings() {
        String policy = "{\"recordingEnabled\":false,\"recordRequestMetadata\":true,\"recordSignature\":true,\"recordSignedDocument\":false,\"recordDtbs\":true,\"retentionDays\":30,\"deleteAfterRetrieval\":true,\"persistenceMode\":\"best_effort\"}";
        stubFor(get(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson(
                        "{\"name\":\"profile\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificateUuid\":\""
                                + CERTIFICATE
                                + "\",\"signingOperationAttributes\":[]},\"workflow\":{\"type\":\"raw_signing\"},\"recordPolicy\":"
                                + policy + ",\"customAttributes\":[]}")));
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));
        assertThat(tool.updateSigningProfile(PROFILE, "{\"recordPolicy\":{\"retentionDays\":90}}")).contains(PROFILE);
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(matchingJsonPath("$.recordPolicy", equalToJson(policy.replace(":30", ":90")))));
    }

    @Test
    void recordRetentionNullSupportsDocumentedIndefiniteRetention() {
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));
        assertThat(tool.updateSigningProfile(PROFILE, "{\"recordPolicy\":{\"retentionDays\":null}}")).contains(PROFILE);
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(equalToJson("{\"recordPolicy\":{\"retentionDays\":null}}", false, true)));
    }

    @Test
    void clearTimestampSourcePreservesOtherWorkflowAndRecordPolicyFields() {
        String policy = "{\"recordingEnabled\":false,\"recordSignature\":true,\"retentionDays\":30,\"persistenceMode\":\"immediate\"}";
        stubContentSigningProfile(TIMESTAMPED_LEVEL, policy);
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));
        assertThat(tool
                .updateSigningProfile(PROFILE,
                        "{\"workflow\":{\"level\":\"signed\",\"timestampSource\":null},\"recordPolicy\":{\"retentionDays\":null}}"))
                .contains(PROFILE);
        String expectedPolicy = policy.replace(":30", ":null");
        String expectedWorkflow = "{\"type\":\"content_signing\",\"family\":\"pades\",\"level\":\"signed\",\"timestampSource\":null,\"signatureFormattingConnectorUuid\":\""
                + CONNECTOR + "\",\"signatureFormattingConnectorAttributes\":[]}";
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(
                        equalToJson("{\"recordPolicy\":" + expectedPolicy + ",\"workflow\":" + expectedWorkflow + "}",
                                false, true)));
    }

    @Test
    void documentSizeCapFailsAsUnknownFieldBeforeMutation() {
        stubContentSigningProfile(SIGNED_LEVEL, "{\"recordingEnabled\":false}");
        assertThat(tool.updateSigningProfile(PROFILE, "{\"workflow\":{\"documentSizeCap\":1024}}"))
                .contains("Unknown signing configuration field");
        verify(0, putRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
    }

    @Test
    void unrelatedUpdateDropsDocumentSizeCapStoredByAnEarlierIlm() {
        stubContentSigningProfile(SIGNED_LEVEL + ",\"documentSizeCap\":1024", "{\"recordingEnabled\":false}");
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));
        assertThat(tool.updateSigningProfile(PROFILE, "{\"description\":\"updated\"}")).contains(PROFILE);
        String expectedWorkflow = "{\"type\":\"content_signing\",\"family\":\"pades\",\"level\":\"signed\",\"signatureFormattingConnectorUuid\":\""
                + CONNECTOR + "\",\"signatureFormattingConnectorAttributes\":[]}";
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(matchingJsonPath("$.description", equalTo("updated")))
                .withRequestBody(matchingJsonPath("$.workflow", equalToJson(expectedWorkflow))));
    }

    @Test
    void nullRecordPolicyFailsBeforeAnyProfileReadOrMutation() {
        assertThat(tool.updateSigningProfile(PROFILE, "{\"recordPolicy\":null}")).containsIgnoringCase("object");
        verify(0, getRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
        verify(0, putRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
    }

    @Test
    void formattingRouteAndWireFieldNamesFollowConnectedVersion() {
        IlmTestSupport.stubIlmVersion("2.18.0");
        stubFor(get(urlEqualTo(BASE + "/signatureFormatterConnectors/" + CONNECTOR + "/formatterAttributes"))
                .willReturn(okJson(EntityLocationConfigurationTest.SCHEMA)));
        assertThat(tool.getSigningFormattingAttributes(CONNECTOR, null, null, null)).contains("path");
        stubFor(post(urlEqualTo(BASE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));
        assertThat(tool
                .createSigningProfile(
                        "{\"name\":\"timestamp\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificateUuid\":\""
                                + CERTIFICATE
                                + "\"},\"workflow\":{\"type\":\"timestamping\",\"signatureFormattingConnectorUuid\":\""
                                + CONNECTOR + "\"}}"))
                .contains(PROFILE);
        verify(postRequestedFor(urlEqualTo(BASE))
                .withRequestBody(matchingJsonPath("$.workflow.signatureFormatterConnectorUuid", equalTo(CONNECTOR)))
                .withRequestBody(
                        matchingJsonPath("$.workflow.signatureFormatterConnectorAttributes[0].content[0].reference",
                                equalTo("default"))));
        IlmTestSupport.stubIlmVersion("2.19.0");
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR + "/formattingAttributes"))
                .willReturn(okJson(EntityLocationConfigurationTest.SCHEMA)));
        assertThat(tool.getSigningFormattingAttributes(CONNECTOR, null, null, null)).contains("path");
    }

    @Test
    void newRecordAndContentFormattingFieldsFailBeforeOldServerMutation() {
        IlmTestSupport.stubIlmVersion("2.18.0");
        assertThat(tool.updateSigningProfile(PROFILE, "{\"recordPolicy\":{\"recordingEnabled\":true}}"))
                .contains("2.19");
        IlmTestSupport.stubIlmVersion("2.20.0");
        assertThat(tool
                .updateSigningProfile(PROFILE,
                        "{\"workflow\":{\"type\":\"content_signing\",\"family\":\"PADES\",\"level\":\"SIGNED\"}}"))
                .contains("2.21");
        verify(0, putRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
        IlmTestSupport.stubIlmVersion("2.17.0");
        assertThat(tool.createSigningProfile("{}")).contains("2.18");
    }

    @Test
    void contentSigningWithoutOptionsFailsBeforeOldServerMutation() {
        IlmTestSupport.stubIlmVersion("2.20.0");
        assertThat(tool
                .createSigningProfile(
                        "{\"name\":\"delegated\",\"signingScheme\":{\"signingScheme\":\"delegated\",\"connectorUuid\":\""
                                + CONNECTOR + "\"},\"workflow\":{\"type\":\"content_signing\"}}"))
                .contains("Content signing", "2.21");
        verify(0, postRequestedFor(urlEqualTo(BASE)));
    }

    @Test
    void signingCapabilityAndTspAssociationOperationsUseSupportedReadsAndPatches() {
        stubFor(get(urlEqualTo(BASE + "/supportedProtocols?signingWorkflowType=timestamping"))
                .willReturn(okJson("[\"tsp\"]")));
        stubFor(get(urlEqualTo(BASE + "/signingCertificates?signingWorkflowType=timestamping"))
                .willReturn(okJson("[{\"uuid\":\"" + CERTIFICATE
                        + "\",\"commonName\":\"certificate\",\"privateKey\":\"SENTINEL_SECRET\"}]")));
        assertThat(tool.getSigningSchemes()).contains("managed", "delegated", "static_key", "one_time_key");
        assertThat(tool.getSigningProtocols("timestamping")).contains("tsp");
        assertThat(tool.getSigningCertificates("timestamping")).contains(CERTIFICATE).doesNotContain("SENTINEL_SECRET");
        assertThat(tool.getSigningOperationAttributes(CERTIFICATE)).contains("settings");
        stubFor(get(urlEqualTo(BASE + "/" + PROFILE + "/protocols/tsp"))
                .willReturn(okJson("{\"enabled\":true,\"tspProfile\":{\"uuid\":\"" + TSP + "\"}}")));
        stubFor(patch(urlEqualTo(BASE + "/" + PROFILE + "/protocols/tsp/activate/" + TSP))
                .willReturn(okJson("{\"enabled\":true}")));
        stubFor(patch(urlEqualTo(BASE + "/" + PROFILE + "/protocols/tsp/deactivate")).willReturn(noContent()));
        assertThat(tool.getSigningTspActivation(PROFILE)).contains(TSP);
        assertThat(tool.activateSigningTsp(PROFILE, TSP)).contains("accepted");
        assertThat(tool.deactivateSigningTsp(PROFILE)).contains("accepted");
        for (String operation : new String[]{"enable", "disable"}) {
            stubFor(patch(urlEqualTo(BASE + "/" + PROFILE + "/" + operation)).willReturn(noContent()));
        }
        stubFor(delete(urlEqualTo(BASE + "/" + PROFILE)).willReturn(noContent()));
        assertThat(tool.enableSigningProfile(PROFILE)).contains("accepted");
        assertThat(tool.disableSigningProfile(PROFILE)).contains("accepted");
        assertThat(tool.deleteSigningProfile(PROFILE)).contains("Deleted");
    }

    @Test
    void modernContentFormattingAndRecordPolicyAreEncodedWithOwnedSchemas() {
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR
                + "/contentSigningAttributes?family=pades&level=signed"))
                .willReturn(okJson(formattingAttributes(EntityLocationConfigurationTest.SCHEMA, "[]"))));
        stubFor(post(urlEqualTo(BASE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\",\"version\":1}")));
        assertThat(tool.getSigningFormattingAttributes(CONNECTOR, "pades", "signed", null)).contains("path");
        assertThat(tool
                .createSigningProfile(
                        "{\"name\":\"content\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificateUuid\":\""
                                + CERTIFICATE
                                + "\"},\"workflow\":{\"type\":\"content_signing\",\"signatureFormattingConnectorUuid\":\""
                                + CONNECTOR
                                + "\",\"family\":\"pades\",\"level\":\"signed\"},\"recordPolicy\":{\"recordingEnabled\":true,\"recordSignedDocument\":true}}"))
                .contains(PROFILE);
        verify(postRequestedFor(urlEqualTo(BASE))
                .withRequestBody(
                        matchingJsonPath("$.workflow.signatureFormattingConnectorAttributes[0].content[0].reference",
                                equalTo("default")))
                .withRequestBody(matchingJsonPath("$.recordPolicy.recordSignedDocument", equalTo("true"))));
    }

    @Test
    void workflowSpecificOptionsAndTimeSourceShapesFailBeforeMutation() {
        assertThat(tool
                .updateSigningProfile(PROFILE, "{\"workflow\":{\"type\":\"raw_signing\",\"qualifiedTimestamp\":true}}"))
                .containsIgnoringCase("workflow");
        verify(0, putRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
    }

    @Test
    void modernManagedContentRequiresFamilyAndLevelBeforeMutation() {
        assertThat(tool
                .updateSigningProfile(PROFILE,
                        "{\"workflow\":{\"type\":\"content_signing\",\"signatureFormattingConnectorUuid\":\""
                                + CONNECTOR + "\"}}"))
                .containsIgnoringCase("family");
        verify(0, putRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
    }

    @Test
    void delegatedSigningRejectsEachManagedFormattingOptionBeforeMutation() {
        String timestampSourceOnly = "\"timestampSource\":{\"type\":\"internal\",\"signingProfile\":{\"uuid\":\"" + TSP
                + "\"}}";
        for (String option : new String[]{SIGNED_LEVEL, timestampSourceOnly, "\"requireNonRepudiation\":true"}) {
            assertThat(tool
                    .createSigningProfile(
                            "{\"name\":\"delegated\",\"signingScheme\":{\"signingScheme\":\"delegated\",\"connectorUuid\":\""
                                    + CONNECTOR + "\"},\"workflow\":{\"type\":\"content_signing\"," + option + "}}"))
                    .as(option)
                    .contains("Delegated signing must omit managed formatting options.");
        }
        verify(0, postRequestedFor(urlEqualTo(BASE)));
    }

    @Test
    void formattingDiscoveryRequiresFamilyWhenOnlyLevelIsSupplied() {
        assertThat(tool.getSigningFormattingAttributes(CONNECTOR, null, "signed", null))
                .contains("Signature family is required");
        verify(0, getRequestedFor(urlMatching(".*/contentSigningAttributes.*")));
    }

    @Test
    void timestampSourceReferenceIsPreservedOnUnrelatedMetadataUpdate() {
        stubFor(get(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson("{\"uuid\":\"" + PROFILE
                        + "\",\"name\":\"profile\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificate\":{\"uuid\":\""
                        + CERTIFICATE
                        + "\"},\"signingOperationAttributes\":[]},\"workflow\":{\"type\":\"content_signing\",\"family\":\"pades\",\"level\":\"timestamped\",\"signatureFormattingConnector\":{\"uuid\":\""
                        + CONNECTOR
                        + "\"},\"signatureFormattingConnectorAttributes\":[],\"timestampSource\":{\"type\":\"internal\",\"signingProfile\":{\"uuid\":\""
                        + TSP + "\"}}},\"customAttributes\":[]}")));
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR
                + "/contentSigningAttributes?family=pades&level=timestamped"))
                .willReturn(okJson(NO_FORMATTING_ATTRIBUTES)));
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson("{\"uuid\":\"" + PROFILE + "\",\"version\":2}")));
        assertThat(tool.updateSigningProfile(PROFILE, "{\"description\":\"updated\"}")).contains(PROFILE);
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(matchingJsonPath("$.workflow.timestampSource.signingProfileUuid", equalTo(TSP))));
    }

    @ParameterizedTest
    @CsvSource({"document_signing,pades", "code_signing,authenticode", "custom_signing,mrtd-sod"})
    void createsAProfileOfEachWorkflowType_whenIlmIsAtLeast222(String workflowType, String family) {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR
                + "/contentSigningAttributes?family=" + family + "&level=signed"))
                .willReturn(okJson(NO_FORMATTING_ATTRIBUTES)));
        stubFor(post(urlEqualTo(BASE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\",\"version\":1}")));

        // when
        String answer = tool.createSigningProfile(managedProfile(workflowType, family));

        // then
        assertThat(answer).contains(PROFILE);
        verify(postRequestedFor(urlEqualTo(BASE))
                .withRequestBody(matchingJsonPath("$.workflow.type", equalTo(workflowType)))
                .withRequestBody(matchingJsonPath("$.workflow.family", equalTo(family))));
    }

    @Test
    void keepsTheWorkflow_whenAnUnrelatedUpdateMeetsACustomSigningProfile() {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        stubSigningProfile("custom_signing", "mrtd-sod", SIGNED_LEVEL, "{\"recordingEnabled\":false}");
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));

        // when
        String answer = tool.updateSigningProfile(PROFILE, "{\"description\":\"updated\"}");

        // then
        assertThat(answer).contains(PROFILE);
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(matchingJsonPath("$.workflow.type", equalTo("custom_signing")))
                .withRequestBody(matchingJsonPath("$.workflow.family", equalTo("mrtd-sod"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"document_signing", "code_signing", "custom_signing"})
    void refusesTheWorkflowType_whenIlmIsOlderThan222(String workflowType) {
        // when
        String saved = tool.createSigningProfile(managedProfile(workflowType, "pades"));
        String protocols = tool.getSigningProtocols(workflowType);
        String certificates = tool.getSigningCertificates(workflowType);

        // then
        assertThat(List.of(saved, protocols, certificates)).allSatisfy(answer -> assertThat(answer).contains("2.22"));
        verify(0, postRequestedFor(urlEqualTo(BASE)));
        verify(0, getRequestedFor(urlEqualTo(BASE + "/certificates/" + CERTIFICATE + "/signatureAttributes")));
    }

    @Test
    void readsProtocolsAndCertificatesOfAWorkflowType_whenIlmIsAtLeast222() {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        stubFor(get(urlEqualTo(BASE + "/supportedProtocols?signingWorkflowType=document_signing"))
                .willReturn(okJson("[\"ilm_native\"]")));
        stubFor(get(urlEqualTo(BASE + "/signingCertificates?signingWorkflowType=document_signing"))
                .willReturn(okJson("[{\"uuid\":\"" + CERTIFICATE + "\"}]")));

        // when
        String protocols = tool.getSigningProtocols("document_signing");
        String certificates = tool.getSigningCertificates("document_signing");

        // then
        assertThat(protocols).contains("ilm_native");
        assertThat(certificates).contains(CERTIFICATE);
    }

    @Test
    void offersTheChoicesOfACallback_whenASigningRequestAttributeDeclaresOne() {
        // given
        String interfaceUuid = "00000000-0000-4000-8000-000000000915";
        String definition = """
                [{"uuid":"00000000-0000-4000-8000-000000000916","name":"option","type":"data","contentType":"string",
                  "version":3,"properties":{"label":"Option","list":true},"attributeCallback":{"dependsOn":[]}}]
                """;
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR
                + "/contentSigningAttributes?family=pades&level=signed"))
                .willReturn(okJson(formattingAttributes("[]", definition))));
        stubFor(get(urlEqualTo("/v2/connectors/" + CONNECTOR))
                .willReturn(okJson(
                        "{\"interfaces\":[{\"uuid\":\"" + interfaceUuid + "\",\"code\":\"signatureFormatting\"}]}")));
        stubFor(post(urlEqualTo("/v2/connectors/" + CONNECTOR + "/callback"))
                .willReturn(okJson("[{\"reference\":\"offered-choice\",\"data\":\"offered-choice\"}]")));

        // when
        String settings = tool.getSigningFormattingAttributes(CONNECTOR, "pades", "signed", null);

        // then
        assertThat(settings).contains("offered-choice");
        verify(postRequestedFor(urlEqualTo("/v2/connectors/" + CONNECTOR + "/callback"))
                .withRequestBody(matchingJsonPath("$.interfaceUuid", equalTo(interfaceUuid))));
    }

    @Test
    void listsProfileAndRequestAttributes_whenTheConnectorDeclaresBoth() {
        // given
        String requestAttribute = EntityLocationConfigurationTest.SCHEMA.replace("\"path\"", "\"reason\"");
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR
                + "/contentSigningAttributes?family=pades&level=signed"))
                .willReturn(okJson(formattingAttributes(EntityLocationConfigurationTest.SCHEMA, requestAttribute))));

        // when
        String settings = tool.getSigningFormattingAttributes(CONNECTOR, "pades", "signed", null);

        // then
        assertThat(settings).contains("path", "reason");
    }

    @Test
    void keepsTheAllowedRequestAttributes_whenAnUnrelatedUpdateMeetsADocumentSigningProfile() {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        stubSigningProfile("document_signing", "pades",
                SIGNED_LEVEL + ",\"allowedSigningRequestAttributes\":[\"location\"]", "{\"recordingEnabled\":false}");
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));

        // when
        String answer = tool.updateSigningProfile(PROFILE, "{\"description\":\"updated\"}");

        // then
        assertThat(answer).contains(PROFILE);
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(
                        matchingJsonPath("$.workflow.allowedSigningRequestAttributes", equalToJson("[\"location\"]"))));
    }

    @Test
    void savesTheAllowedRequestAttributes_whenTheCallerNamesThem() {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        stubSigningProfile("document_signing", "pades", SIGNED_LEVEL, "{\"recordingEnabled\":false}");
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));

        // when
        tool.updateSigningProfile(PROFILE, "{\"workflow\":{\"allowedSigningRequestAttributes\":[\"reason\"]}}");

        // then
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(
                        matchingJsonPath("$.workflow.allowedSigningRequestAttributes", equalToJson("[\"reason\"]"))));
    }

    @Test
    void keepsTheCertificateRequirements_whenAnUnrelatedUpdateMeetsARawSigningProfile() {
        // given
        String workflow = "{\"type\":\"raw_signing\",\"requireNonRepudiation\":true,\"requiredExtendedKeyUsageOids\":[\"1.3.6.1.5.5.7.3.36\"]}";
        stubFor(get(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson(
                        "{\"name\":\"profile\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificateUuid\":\""
                                + CERTIFICATE + "\",\"signingOperationAttributes\":[]},\"workflow\":" + workflow
                                + ",\"customAttributes\":[]}")));
        stubFor(put(urlEqualTo(BASE + "/" + PROFILE)).willReturn(okJson("{\"uuid\":\"" + PROFILE + "\"}")));

        // when
        String answer = tool.updateSigningProfile(PROFILE, "{\"description\":\"updated\"}");

        // then
        assertThat(answer).contains(PROFILE);
        verify(putRequestedFor(urlEqualTo(BASE + "/" + PROFILE))
                .withRequestBody(matchingJsonPath("$.workflow", equalToJson(workflow))));
    }

    @Test
    void namesTheReplacingTypes_whenContentSigningIsRequestedFromIlm222() {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");

        // when
        String saved = tool.createSigningProfile(managedProfile("content_signing", "pades"));
        String protocols = tool.getSigningProtocols("content_signing");
        String certificates = tool.getSigningCertificates("content_signing");

        // then
        assertThat(List.of(saved, protocols, certificates))
                .allSatisfy(
                        answer -> assertThat(answer).contains("document_signing", "code_signing", "custom_signing"));
        verify(0, postRequestedFor(urlEqualTo(BASE)));
        verify(0, getRequestedFor(urlMatching(".*signingWorkflowType=content_signing")));
    }

    @Test
    void refusesAnUnknownWorkflowType_beforeAskingIlm() {
        // when
        String saved = tool.createSigningProfile(managedProfile("email_signing", "pades"));
        String protocols = tool.getSigningProtocols("email_signing");

        // then
        assertThat(List.of(saved, protocols))
                .allSatisfy(answer -> assertThat(answer).contains("Signing workflow type must use a supported code."));
        verify(0, postRequestedFor(urlEqualTo(BASE)));
        verify(0, getRequestedFor(urlMatching(".*supportedProtocols.*")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"document_signing", "code_signing", "custom_signing"})
    void refusesATimestampSourceThatDoesNotFitTheLevel(String workflowType) {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        String signed = managedProfile(workflowType, "pades");
        String source = "\"timestampSource\":{\"type\":\"internal\",\"signingProfileUuid\":\"" + TSP + "\"}";

        // when
        String signedWithSource = tool.createSigningProfile(signed.replace(SIGNED_LEVEL, SIGNED_LEVEL + "," + source));
        String timestampedWithoutSource = tool
                .createSigningProfile(signed.replace(SIGNED_LEVEL, "\"level\":\"timestamped\""));

        // then
        assertThat(signedWithSource).contains("Signed level must omit timestampSource.");
        assertThat(timestampedWithoutSource).contains("Timestamped levels require an internal timestampSource.");
        verify(0, postRequestedFor(urlEqualTo(BASE)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"document_signing", "code_signing", "custom_signing"})
    void refusesAManagedWorkflowWithoutFamilyOrLevel(String workflowType) {
        // given
        IlmTestSupport.stubIlmVersion("2.22.0");
        String complete = managedProfile(workflowType, "pades");

        // when
        String withoutFamily = tool.createSigningProfile(complete.replace("\"family\":\"pades\",", ""));
        String withoutLevel = tool.createSigningProfile(complete.replace("," + SIGNED_LEVEL, ""));

        // then
        assertThat(withoutFamily).contains("Signature family is required");
        assertThat(withoutLevel).contains("Signature level must use a supported code.");
        verify(0, getRequestedFor(urlMatching(".*/contentSigningAttributes.*")));
        verify(0, postRequestedFor(urlEqualTo(BASE)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"long_term", "archival"})
    void refusesALevelIlmDoesNotOffer(String level) {
        // when
        String answer = tool.getSigningFormattingAttributes(CONNECTOR, "pades", level, null);

        // then
        assertThat(answer).contains("Signature level must use a supported code.");
        verify(0, getRequestedFor(urlMatching(".*/contentSigningAttributes.*")));
    }

    @Test
    void refusesANewWorkflowTypeOnUpdate_beforeReadingTheProfile_whenIlmIsOlderThan222() {
        // when
        String answer = tool.updateSigningProfile(PROFILE, "{\"workflow\":{\"type\":\"document_signing\"}}");

        // then
        assertThat(answer).contains("2.22");
        verify(0, getRequestedFor(urlEqualTo(BASE + "/" + PROFILE)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PADES", "9pades", "pades&level=archival"})
    void refusesAMalformedFamilyCode_beforeReadingFormattingAttributes(String family) {
        // when
        String answer = tool.getSigningFormattingAttributes(CONNECTOR, family, "signed", null);

        // then
        assertThat(answer).contains("Signature family must be a signature family code");
        verify(0, getRequestedFor(urlMatching(".*/contentSigningAttributes.*")));
    }

    private static String formattingAttributes(String profileAttributes, String requestAttributes) {
        return "{\"signingProfileAttributes\":%s,\"signingRequestAttributes\":%s}"
                .formatted(profileAttributes, requestAttributes);
    }

    private static String managedProfile(String workflowType, String family) {
        return """
                {"name":"profile",
                 "signingScheme":{"signingScheme":"managed","managedSigningType":"static_key","certificateUuid":"%s"},
                 "workflow":{"type":"%s","signatureFormattingConnectorUuid":"%s","family":"%s","level":"signed"}}"""
                .formatted(CERTIFICATE, workflowType, CONNECTOR, family);
    }

    private static void stubContentSigningProfile(String storedLevel, String recordPolicy) {
        stubSigningProfile("content_signing", "pades", storedLevel, recordPolicy);
    }

    /**
     * Stubs a stored profile that signs content and the signed level's formatting attributes, the level every caller
     * saves.
     */
    private static void stubSigningProfile(String workflowType, String family, String storedLevel,
            String recordPolicy) {
        stubFor(get(urlEqualTo(BASE + "/" + PROFILE))
                .willReturn(okJson(
                        "{\"name\":\"profile\",\"signingScheme\":{\"signingScheme\":\"managed\",\"managedSigningType\":\"static_key\",\"certificateUuid\":\""
                                + CERTIFICATE + "\",\"signingOperationAttributes\":[]},\"workflow\":{\"type\":\""
                                + workflowType + "\",\"family\":\"" + family + "\"," + storedLevel
                                + ",\"signatureFormattingConnectorUuid\":\"" + CONNECTOR
                                + "\",\"signatureFormattingConnectorAttributes\":[]},\"recordPolicy\":" + recordPolicy
                                + ",\"customAttributes\":[]}")));
        stubFor(get(urlEqualTo(BASE + "/signatureFormattingConnectors/" + CONNECTOR
                + "/contentSigningAttributes?family=" + family + "&level=signed"))
                .willReturn(okJson(NO_FORMATTING_ATTRIBUTES)));
    }
}
