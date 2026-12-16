package com.otilm.mcp.tool;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.otilm.mcp.IlmTestSupport;
import com.otilm.mcp.client.ConfigurationApiClient;
import com.otilm.mcp.client.IlmApiClient;
import com.otilm.mcp.service.PlatformVersionCheck;
import com.otilm.mcp.service.TrustServiceImpl;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.noContent;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;

@WireMockTest
class TrustToolTest {

    private static final String ID = "00000000-0000-4000-8000-000000000001";
    private static final String CONTENT = "YWJj";
    private static final String V1 = "/v1/trustedCertificates";
    private static final String V2 = "/v2/trustedCertificates";
    private static final String CERTIFICATE = "00000000-0000-4000-8000-000000000002";
    private static final String ROW = """
            {"uuid":"%s","certificateUuid":"%s","subject":"CN=Root",
             "certificateContent":"private-sentinel","purposes":["validation","platform"],
             "platformState":"failed","platformStateMessage":"The platform rollout failed",
             "expiring":true,"archived":false}
            """.formatted(ID, CERTIFICATE);
    private static final String LIST = V2 + "/list";
    private static final String LIST_PAGE = """
            {"items":[{"uuid":"%s","certificateUuid":"%s","subject":"CN=Root",
             "purposes":["validation","platform"],"platformState":"failed",
             "platformStateMessage":"The platform rollout failed","expiring":false,"archived":true}],
             "itemsPerPage":5,"pageNumber":2,"totalItems":6,"totalPages":2}
            """.formatted(ID, CERTIFICATE);

    private TrustTool tool;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        var api = new ConfigurationApiClient(IlmApiClient.restClientBuilder(wm.getHttpBaseUrl()).build());
        tool = new TrustTool(new TrustServiceImpl(api, new PlatformVersionCheck(IlmTestSupport.client(wm))));
    }

    private static String bulkResult(String item) {
        return "{\"items\":[" + item + "]}";
    }

    @Nested
    class FromIlm221 {

        @BeforeEach
        void connected() {
            IlmTestSupport.stubIlmVersion("2.21.0");
        }

        @Test
        void addSendsThePurposesAndReturnsTheAddedCertificate() {
            stubFor(post(urlEqualTo(V2)).willReturn(okJson(bulkResult("""
                    {"reference":"ba7816bf","uuid":"%s","success":true}""".formatted(ID)))));
            stubFor(get(urlEqualTo(V2 + "/" + ID)).willReturn(okJson(ROW)));

            assertThat(tool.addTrustedCertificate(CONTENT, "[\"validation\",\"platform\"]"))
                    .contains("Trusted certificate added", ID, "certificateUuid: " + CERTIFICATE, "CN=Root",
                            "validation", "platform", "failed", "The platform rollout failed")
                    .doesNotContain("private-sentinel");
            verify(postRequestedFor(urlEqualTo(V2))
                    .withRequestBody(equalToJson(
                            "{\"certificateContent\":\"YWJj\",\"purposes\":[\"validation\",\"platform\"]}")));
            verify(0, postRequestedFor(urlEqualTo(V1)));
        }

        @Test
        void addShowsWhatIlmSaidAboutAnAddedCertificate() {
            stubFor(post(urlEqualTo(V2)).willReturn(okJson(bulkResult("""
                    {"reference":"ba7816bf","uuid":"%s","success":true,
                     "message":"The platform did not apply the change"}""".formatted(ID)))));
            stubFor(get(urlEqualTo(V2 + "/" + ID)).willReturn(okJson(ROW)));

            assertThat(tool.addTrustedCertificate(CONTENT, "[\"platform\"]"))
                    .contains(ID, "The platform did not apply the change");
        }

        @Test
        void addReturnsTheRefusalReasonWithoutReadingBack() {
            stubFor(post(urlEqualTo(V2)).willReturn(okJson(bulkResult("""
                    {"reference":"ba7816bf","success":false,"message":"The certificate has expired"}"""))));

            assertThat(tool.addTrustedCertificate(CONTENT, "[\"validation\"]"))
                    .contains("ILM refused", "The certificate has expired");
            verify(0, getRequestedFor(urlMatching(V2 + "/.*")));
        }

        @Test
        void addKeepsTheUuidWhenTheAddedCertificateCannotBeRead() {
            stubFor(post(urlEqualTo(V2)).willReturn(okJson(bulkResult("""
                    {"reference":"ba7816bf","uuid":"%s","success":true}""".formatted(ID)))));
            stubFor(get(urlEqualTo(V2 + "/" + ID)).willReturn(aResponse().withStatus(403)));

            assertThat(tool.addTrustedCertificate(CONTENT, "[\"platform\"]"))
                    .contains("Trusted certificate added", ID, "could not be read", "HTTP 403");
        }

        @Test
        void aFailedAddWithThePlatformPurposeReportsOnlyTheStatus() {
            stubFor(post(urlEqualTo(V2)).willReturn(aResponse().withStatus(422)));

            assertThat(tool.addTrustedCertificate(CONTENT, "[\"validation\",\"platform\"]"))
                    .contains("HTTP 422")
                    .doesNotContain("platform trust", "validation purpose only");
        }

        @Test
        void addReportsAnAnswerWithoutAResultEntry() {
            stubFor(post(urlEqualTo(V2)).willReturn(okJson("{\"items\":[]}")));

            assertThat(tool.addTrustedCertificate(CONTENT, "[\"platform\"]")).contains("no result");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", " ", "[]"})
        void addWithoutPurposesIsRefusedBeforeCallingIlm(String purposes) {
            assertThat(tool.addTrustedCertificate(CONTENT, purposes))
                    .contains("purposes", "validation", "platform", "2.21");
            verify(0, postRequestedFor(anyUrl()));
        }

        @ParameterizedTest
        @ValueSource(strings = {"[\"signing\"]", "[\"platform\",\"platform\"]", "platform", "[1]"})
        void addRefusesPurposesThatAreNotAnArrayOfAllowedValues(String purposes) {
            assertThat(tool.addTrustedCertificate(CONTENT, purposes)).contains("validation", "platform");
            verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        void addStillValidatesTheCertificateContent() {
            assertThat(tool.addTrustedCertificate("private-sentinel", "[\"platform\"]"))
                    .contains("Base64")
                    .doesNotContain("private-sentinel");
            verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        void listSearchesTheRequestedPageWithPurposesAndPlatformState() {
            stubFor(post(urlEqualTo(LIST)).willReturn(okJson(LIST_PAGE)));

            assertThat(tool.listTrustedCertificates(2, 5))
                    .contains(ID, "certificateUuid: " + CERTIFICATE, "purposes", "validation", "platform",
                            "platformState: failed", "platformStateMessage: The platform rollout failed",
                            "expiring: false", "archived: true", "totalItems: 6", "pageNumber: 2", "totalPages: 2");
            verify(postRequestedFor(urlEqualTo(LIST))
                    .withRequestBody(equalToJson("{\"filters\":[],\"itemsPerPage\":5,\"pageNumber\":2}", true, true))
                    .withRequestBody(matchingJsonPath("$.filters", equalToJson("[]"))));
            verify(0, getRequestedFor(urlEqualTo(V2)));
            verify(0, getRequestedFor(urlMatching(V1 + ".*")));
        }

        @Test
        void listStartsAtTheFirstPageOfTen() {
            stubFor(post(urlEqualTo(LIST)).willReturn(okJson(LIST_PAGE)));

            assertThat(tool.listTrustedCertificates(null, null)).contains("CN=Root");
            verify(postRequestedFor(urlEqualTo(LIST))
                    .withRequestBody(equalToJson("{\"filters\":[],\"itemsPerPage\":10,\"pageNumber\":1}", true, true))
                    .withRequestBody(matchingJsonPath("$.filters", equalToJson("[]"))));
        }

        @Test
        void listRefusesPagingThatIsNotPositive() {
            assertThat(tool.listTrustedCertificates(0, null)).contains("positive");
            assertThat(tool.listTrustedCertificates(null, -1)).contains("positive");
            verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        void listRefusesMoreThanAThousandItemsPerPage() {
            stubFor(post(urlEqualTo(LIST)).willReturn(okJson(LIST_PAGE)));

            assertThat(tool.listTrustedCertificates(null, 1001)).contains("at most 1000");
            verify(0, postRequestedFor(anyUrl()));
            assertThat(tool.listTrustedCertificates(null, 1000)).contains("CN=Root");
            verify(postRequestedFor(urlEqualTo(LIST))
                    .withRequestBody(equalToJson("{\"itemsPerPage\":1000}", true, true)));
        }

        @Test
        void getReadsTheDetailWithPurposesAndPlatformState() {
            stubFor(get(urlEqualTo(V2 + "/" + ID)).willReturn(okJson(ROW)));

            assertThat(tool.getTrustedCertificate(ID))
                    .contains(ID, "certificateUuid: " + CERTIFICATE, "purposes", "validation", "platformState: failed",
                            "expiring: true", "archived: false")
                    .doesNotContain("private-sentinel");
            verify(0, getRequestedFor(urlMatching(V1 + ".*")));
        }

        @Test
        void deleteSendsARemoveWithTheOneUuid() {
            stubFor(delete(urlEqualTo(V2)).willReturn(okJson(bulkResult("""
                    {"reference":"%s","uuid":"%s","success":true}""".formatted(ID, ID)))));

            assertThat(tool.deleteTrustedCertificate(ID))
                    .contains("ILM removed all purposes", ID, "stays in the inventory",
                            "Any platform trust ends once the platform applies the removal",
                            "list_trusted_certificates")
                    .doesNotContain("All trust was removed", "deployment configuration");
            verify(deleteRequestedFor(urlEqualTo(V2)).withRequestBody(equalToJson("{\"uuids\":[\"" + ID + "\"]}")));
            verify(0, deleteRequestedFor(urlEqualTo(V1 + "/" + ID)));
        }

        @Test
        void deleteReportsAFailedPlatformRemovalAsNotDone() {
            stubFor(delete(urlEqualTo(V2))
                    .willReturn(okJson(bulkResult("""
                            {"reference":"%s","uuid":"%s","success":true,"message":"The platform removal failed"}"""
                            .formatted(ID, ID)))));

            assertThat(tool.deleteTrustedCertificate(ID))
                    .contains(ID, "The platform removal failed", "platform may still trust",
                            "until the removal is re-applied")
                    .doesNotContain("in progress");
        }

        @Test
        void deleteReturnsTheRefusalReason() {
            stubFor(delete(urlEqualTo(V2)).willReturn(okJson(bulkResult("""
                    {"reference":"%s","success":false,"message":"Trusted certificate not found"}""".formatted(ID)))));

            assertThat(tool.deleteTrustedCertificate(ID)).contains("ILM refused", "Trusted certificate not found");
        }

        @Test
        void deleteValidatesTheUuidBeforeCallingIlm() {
            assertThat(tool.deleteTrustedCertificate("../private-sentinel"))
                    .contains("UUID")
                    .doesNotContain("private-sentinel");
            verify(0, deleteRequestedFor(anyUrl()));
        }
    }

    @Test
    void anUnreadableVersionUsesV2() {
        IlmTestSupport.stubIlmVersion("development");
        stubFor(post(urlEqualTo(LIST)).willReturn(okJson(LIST_PAGE)));

        assertThat(tool.listTrustedCertificates(null, null)).contains("platformState: failed");
    }

    @Nested
    class BeforeIlm221 {

        @BeforeEach
        void connected() {
            IlmTestSupport.stubIlmVersion("2.20.0");
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "[]", "[\"platform\"]"})
        void addSendsTheV1RequestForPlatformTrust(String purposes) {
            stubFor(post(urlEqualTo(V1)).willReturn(okJson("{\"uuid\":\"" + ID + "\"}")));

            assertThat(tool.addTrustedCertificate(CONTENT, purposes)).contains("Trusted certificate added", ID);
            verify(postRequestedFor(urlEqualTo(V1)).withRequestBody(equalToJson("{\"certificateContent\":\"YWJj\"}")));
            verify(0, postRequestedFor(urlEqualTo(V2)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"[\"validation\"]", "[\"platform\",\"validation\"]"})
        void addWithTheValidationPurposeIsRefused(String purposes) {
            assertThat(tool.addTrustedCertificate(CONTENT, purposes))
                    .contains("validation", "2.21", "2.20.0", "On this ILM the tool manages platform trust only");
            verify(0, postRequestedFor(anyUrl()));
        }

        @Test
        void listGetAndDeleteKeepTheV1Calls() {
            String row = "{\"uuid\":\"" + ID + "\",\"subject\":\"CN=Root\",\"thumbprint\":\"AB:CD\"}";
            stubFor(get(urlEqualTo(V1)).willReturn(okJson("[" + row + "]")));
            stubFor(get(urlEqualTo(V1 + "/" + ID)).willReturn(okJson(row)));
            stubFor(delete(urlEqualTo(V1 + "/" + ID)).willReturn(noContent()));

            assertThat(tool.listTrustedCertificates(2, 5))
                    .contains("CN=Root", "AB:CD")
                    .doesNotContain("purposes", "totalItems");
            assertThat(tool.getTrustedCertificate(ID)).contains("CN=Root").doesNotContain("platformState");
            assertThat(tool.deleteTrustedCertificate(ID)).contains("deleted");
            verify(deleteRequestedFor(urlEqualTo(V1 + "/" + ID)));
            verify(0, getRequestedFor(urlMatching(V2 + ".*")));
            verify(0, postRequestedFor(urlEqualTo(LIST)));
            verify(0, deleteRequestedFor(urlEqualTo(V2)));
        }
    }

    @Test
    void anIlmBefore218IsToldTheMinimumVersion() {
        IlmTestSupport.stubIlmVersion("2.17.0");

        assertThat(tool.listTrustedCertificates(null, null)).contains("2.18", "2.17.0");
        verify(0, getRequestedFor(urlMatching(".*/trustedCertificates.*")));
    }

    @Test
    void descriptionsNameThePurposesAndIlm221() {
        assertThat(description("addTrustedCertificate"))
                .contains("validation", "platform", "2.21", "does not manage platform trust", "already trusted",
                        "platform removal is still pending when the add brings a purpose it lacks",
                        "restores its platform purpose", "adding only validation leaves the removal running");
        assertThat(description("deleteTrustedCertificate"))
                .contains("2.21", "removes all its purposes", "does not manage platform trust",
                        "refuses to remove a certificate trusted for the platform", "deployment configuration");
        assertThat(description("listTrustedCertificates"))
                .contains("purposes", "2.21", "platform state with its message", "one page");
        for (McpToolParam paging : Arrays
                .stream(method("listTrustedCertificates").getParameters())
                .map(parameter -> parameter.getAnnotation(McpToolParam.class))
                .toList()) {
            assertThat(paging.required()).isFalse();
            assertThat(paging.description()).contains("2.21");
        }
        assertThat(method("listTrustedCertificates").getParameters()[1].getAnnotation(McpToolParam.class).description())
                .contains("at most 1000");
        assertThat(description("getTrustedCertificate")).contains("purposes", "2.21");
        Method add = method("addTrustedCertificate");
        McpToolParam purposes = add.getParameters()[1].getAnnotation(McpToolParam.class);
        assertThat(purposes.required()).isFalse();
        assertThat(purposes.description()).contains("validation", "platform", "2.21");
        assertThat(add.getParameters()[0].getAnnotation(McpToolParam.class).description())
                .contains("one certificate", "permission to create certificates");
    }

    private static String description(String name) {
        return method(name).getAnnotation(McpTool.class).description();
    }

    private static Method method(String name) {
        return Arrays
                .stream(TrustTool.class.getMethods())
                .filter(method -> method.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
