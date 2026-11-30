package com.otilm.mcp.tool;

import io.modelcontextprotocol.spec.McpSchema;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Gives every tool a human-readable title derived from its name, such as "Get RA profile" for get_ra_profile.
 */
public final class ToolTitles {

    private static final Map<String, String> ACRONYMS = Map
            .ofEntries(Map.entry("acme", "ACME"), Map.entry("cbom", "CBOM"), Map.entry("cboms", "CBOMs"),
                    Map.entry("cmp", "CMP"), Map.entry("csr", "CSR"), Map.entry("eab", "EAB"),
                    Map.entry("oauth", "OAuth"), Map.entry("oid", "OID"), Map.entry("oids", "OIDs"),
                    Map.entry("pqc", "PQC"), Map.entry("ra", "RA"), Map.entry("scep", "SCEP"), Map.entry("tsp", "TSP"));

    private ToolTitles() {
    }

    public static String of(String name) {
        String words = Arrays
                .stream(name.split("_"))
                .filter(word -> !word.isEmpty())
                .map(word -> ACRONYMS.getOrDefault(word, word))
                .collect(Collectors.joining(" "));
        return words.isEmpty() ? name : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    public static McpSchema.Tool titled(McpSchema.Tool tool) {
        String title = of(tool.name());
        McpSchema.ToolAnnotations hints = tool.annotations();
        McpSchema.ToolAnnotations titledHints = hints == null
                ? null
                : new McpSchema.ToolAnnotations(title, hints.readOnlyHint(), hints.destructiveHint(),
                        hints.idempotentHint(), hints.openWorldHint(), hints.returnDirect());
        return new McpSchema.Tool(tool.name(), title, tool.description(), tool.inputSchema(), tool.outputSchema(),
                titledHints, tool.meta(), tool.icons());
    }
}
