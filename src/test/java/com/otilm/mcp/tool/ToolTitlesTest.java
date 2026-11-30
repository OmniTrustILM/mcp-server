package com.otilm.mcp.tool;

import io.modelcontextprotocol.spec.McpSchema;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ToolTitlesTest {

    @ParameterizedTest
    @CsvSource({
            "get_certificate, Get certificate",
            "get_ra_profile, Get RA profile",
            "generate_acme_eab_key, Generate ACME EAB key",
            "search_cbom_assets, Search CBOM assets",
            "list_cmp_profiles, List CMP profiles",
            "list_system_oids, List system OIDs",
            "explain_crypto_asset_pqc_verdict, Explain crypto asset PQC verdict",
            "replace_oauth_providers, Replace OAuth providers",
            "get_csr_attributes, Get CSR attributes",
            "search_tsp_profiles, Search TSP profiles",
            "list_scep_profiles, List SCEP profiles",
            "get_cbom_versions, Get CBOM versions",
            "search_cboms, Search CBOMs",
            "get_custom_oid, Get custom OID",
            "material, Material"})
    void titleReadsTheNameAsWords(String name, String title) {
        assertThat(ToolTitles.of(name)).isEqualTo(title);
    }

    @Test
    void nameWithoutWordsStaysAsItIs() {
        assertThat(ToolTitles.of("_")).isEqualTo("_");
    }

    @Test
    void titledToolKeepsEverythingElse() {
        McpSchema.ToolAnnotations hints = new McpSchema.ToolAnnotations("", true, false, true, false, null);
        McpSchema.Tool tool = new McpSchema.Tool("get_key", null, "Reads a key.", Map.of("type", "object"),
                Map.of("type", "string"), hints, Map.of("k", "v"), List.of());

        McpSchema.Tool titled = ToolTitles.titled(tool);

        assertThat(titled.title()).isEqualTo("Get key");
        assertThat(titled.annotations())
                .isEqualTo(new McpSchema.ToolAnnotations("Get key", true, false, true, false, null));
        assertThat(titled).usingRecursiveComparison().ignoringFields("title", "annotations").isEqualTo(tool);
    }

    @Test
    void toolWithoutHintsStaysWithoutHints() {
        McpSchema.Tool tool = new McpSchema.Tool("get_key", null, "Reads a key.", Map.of(), null, null, null, null);

        assertThat(ToolTitles.titled(tool).annotations()).isNull();
        assertThat(ToolTitles.titled(tool).title()).isEqualTo("Get key");
    }
}
