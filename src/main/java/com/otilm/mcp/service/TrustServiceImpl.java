package com.otilm.mcp.service;

import com.otilm.api.model.client.certificate.SearchRequestDto;
import com.otilm.mcp.client.ConfigurationApiClient;
import com.otilm.mcp.client.ConfigurationApiClient.ApiException;
import java.util.Base64;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import static com.otilm.mcp.service.ConfigurationSupport.describe;
import static com.otilm.mcp.service.ConfigurationSupport.list;
import static com.otilm.mcp.service.ConfigurationSupport.run;
import static com.otilm.mcp.service.ConfigurationSupport.uuid;

@Service
public class TrustServiceImpl implements TrustService {
    private static final String V1 = "/v1/trustedCertificates";
    private static final String V2 = "/v2/trustedCertificates";
    private static final String BY_UUID = "/{uuid}";
    private static final String UUID_LABEL = "Trusted certificate UUID";
    private static final String ADDED = "Trusted certificate added";
    private static final String VALIDATION = "validation";
    private static final String PLATFORM = "platform";
    private static final String MESSAGE = "message";
    private static final Set<String> PURPOSES = Set.of(VALIDATION, PLATFORM);
    private static final String PURPOSES_FORMAT = "Purposes must be a JSON array of distinct values: validation, "
            + "platform.";
    private static final String PURPOSES_REQUIRED = "ILM 2.21 or later requires purposes for a trusted certificate: "
            + "a JSON array with validation, platform or both.";
    private static final String[] FIELDS = {
            "uuid",
            "certificateUuid",
            "subject",
            "issuer",
            "san",
            "serialNumber",
            "thumbprint",
            "notBefore",
            "notAfter",
            "purposes",
            "platformState",
            "platformStateMessage",
            "expiring",
            "archived"};
    private static final int MAXIMUM_ITEMS_PER_PAGE = 1000;
    private final ConfigurationApiClient api;
    private final PlatformVersionCheck versions;

    public TrustServiceImpl(ConfigurationApiClient api, PlatformVersionCheck versions) {
        this.api = api;
        this.versions = versions;
    }

    @Override
    public String listTrustedCertificates(Integer pageNumber, Integer itemsPerPage) {
        return execute(
                () -> list("Trusted certificates", api.post(V2 + "/list", page(pageNumber, itemsPerPage)), FIELDS),
                older -> list("Trusted certificates", api.get(V1), FIELDS));
    }

    @Override
    public String getTrustedCertificate(String uuid) {
        return execute(() -> describe("Trusted certificate", api.get(V2 + BY_UUID, uuid(uuid, UUID_LABEL)), FIELDS),
                older -> describe("Trusted certificate", api.get(V1 + BY_UUID, uuid(uuid, UUID_LABEL)), FIELDS));
    }

    @Override
    public String addTrustedCertificate(String certificateContent, String purposes) {
        return execute(() -> add(content(certificateContent), purposes(purposes)), older -> {
            String content = content(certificateContent);
            if (includes(purposes(purposes), VALIDATION)) {
                throw new IllegalArgumentException(older + " On this ILM the tool manages platform trust only, so the "
                        + "validation purpose cannot be added.");
            }
            return describe(ADDED,
                    api.post(V1, AdministrationInput.JSON.createObjectNode().put("certificateContent", content)),
                    FIELDS);
        });
    }

    @Override
    public String deleteTrustedCertificate(String uuid) {
        return execute(() -> remove(uuid(uuid, UUID_LABEL)), older -> {
            api.delete(V1 + BY_UUID, uuid(uuid, UUID_LABEL));
            return "Trusted certificate deleted.";
        });
    }

    private String add(String content, ArrayNode purposes) {
        if (purposes.isEmpty()) {
            throw new IllegalArgumentException(PURPOSES_REQUIRED);
        }
        ObjectNode request = AdministrationInput.JSON.createObjectNode().put("certificateContent", content);
        request.set("purposes", purposes);
        JsonNode result;
        try {
            result = api.post(V2, request);
        } catch (ApiException refused) {
            if (includes(purposes, PLATFORM)) {
                throw new ApiException(refused.getMessage() + " ILM answers HTTP 422 to a request with the platform "
                        + "purpose when it does not manage platform trust in this deployment; in that case add with "
                        + "the validation purpose only.");
            }
            throw refused;
        }
        JsonNode item = item(result);
        if (!item.path("success").asBoolean()) {
            return refusal("ILM refused the certificate.", item);
        }
        String uuid = item.path("uuid").asString("");
        StringBuilder output = new StringBuilder();
        try {
            output.append(describe(ADDED, api.get(V2 + BY_UUID, uuid(uuid, UUID_LABEL)), FIELDS));
        } catch (IllegalArgumentException | ApiException unreadable) {
            TextFormat.title(output, ADDED);
            TextFormat.field(output, "", "uuid", uuid);
            TextFormat
                    .field(output, "", "note",
                            "The trusted certificate was added but could not be read: " + unreadable.getMessage());
        }
        TextFormat.field(output, "", MESSAGE, item.path(MESSAGE).asString(null));
        return output.toString();
    }

    private String remove(String uuid) {
        ObjectNode request = AdministrationInput.JSON.createObjectNode();
        request.set("uuids", AdministrationInput.JSON.createArrayNode().add(uuid));
        JsonNode item = item(api.deleteJson(V2, request));
        if (!item.path("success").asBoolean()) {
            return refusal("ILM refused to remove the trusted certificate.", item);
        }
        String message = item.path(MESSAGE).asString("");
        StringBuilder output = new StringBuilder();
        if (message.isBlank()) {
            TextFormat.title(output, "Trusted certificate removed");
            TextFormat.field(output, "", "uuid", uuid);
            output
                    .append("Every purpose ILM manages was removed and the certificate stays in the inventory; trust "
                            + "set in the deployment configuration is not changed. A platform removal still in "
                            + "progress shows in list_trusted_certificates.\n");
        } else {
            TextFormat.title(output, "Trusted certificate removed in ILM only");
            TextFormat.field(output, "", "uuid", uuid);
            TextFormat.field(output, "", MESSAGE, message);
            output
                    .append("ILM no longer trusts the certificate, but the platform may still trust it until the "
                            + "removal is re-applied in ILM. The certificate stays in the inventory.\n");
        }
        return output.toString();
    }

    private static JsonNode item(JsonNode result) {
        JsonNode items = result.path("items");
        if (!items.isArray() || items.isEmpty()) {
            throw new ApiException("ILM returned no result for the trusted certificate.");
        }
        return items.get(0);
    }

    private static String refusal(String summary, JsonNode item) {
        String reason = item.path(MESSAGE).asString("");
        return reason.isBlank() ? summary : summary + " Reason: " + reason;
    }

    private static SearchRequestDto page(Integer pageNumber, Integer itemsPerPage) {
        if (pageNumber != null && pageNumber < 1 || itemsPerPage != null && itemsPerPage < 1) {
            throw new IllegalArgumentException("Pagination must use positive page and item counts.");
        }
        if (itemsPerPage != null && itemsPerPage > MAXIMUM_ITEMS_PER_PAGE) {
            throw new IllegalArgumentException("Items per page must be at most " + MAXIMUM_ITEMS_PER_PAGE + ".");
        }
        return SearchRequests.of(new SearchRequestDto(), null, itemsPerPage, pageNumber);
    }

    private static String content(String certificateContent) {
        try {
            if (certificateContent == null || certificateContent.isBlank() || certificateContent.length() > 7_000_000) {
                throw new IllegalArgumentException();
            }
            if (Base64.getDecoder().decode(certificateContent).length > 5 * 1024 * 1024) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Certificate content must be Base64 containing at most 5 MiB.");
        }
        return certificateContent;
    }

    private static ArrayNode purposes(String purposes) {
        ArrayNode values;
        try {
            values = CryptoInput.strings(purposes, false);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(PURPOSES_FORMAT);
        }
        for (JsonNode value : values) {
            if (!PURPOSES.contains(value.asString())) {
                throw new IllegalArgumentException(PURPOSES_FORMAT);
            }
        }
        return values;
    }

    private static boolean includes(ArrayNode values, String purpose) {
        for (JsonNode value : values) {
            if (purpose.equals(value.asString())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Runs the v2 call against ILM 2.21 or later, or when the version cannot be read, and the v1 call against ILM 2.18
     * to 2.20; the v1 call receives the message naming the connected version.
     */
    private String execute(Supplier<String> current, UnaryOperator<String> older) {
        return run("managing trusted certificates", () -> {
            var before221 = versions.unsupported(IlmFeature.TRUSTED_CERTIFICATE_PURPOSES);
            if (before221.isEmpty()) {
                return current.get();
            }
            return versions.unsupported(IlmFeature.TRUSTED_CERTIFICATES).orElseGet(() -> older.apply(before221.get()));
        });
    }
}
