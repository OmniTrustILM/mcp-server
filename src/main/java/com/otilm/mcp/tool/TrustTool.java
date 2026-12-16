package com.otilm.mcp.tool;

import com.otilm.mcp.service.TrustService;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
public class TrustTool {
    private final TrustService service;

    public TrustTool(TrustService service) {
        this.service = service;
    }

    @McpTool(name = "list_trusted_certificates",
            description = "List trusted certificate metadata (ILM 2.18+). From ILM 2.21 it returns one page with the "
                    + "total count, and each certificate shows its purposes (validation, platform) and its platform "
                    + "state with its message. Older ILM versions return every trusted certificate.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public String listTrustedCertificates(
            @McpToolParam(description = "Page number starting at 1, default 1; used from ILM 2.21",
                    required = false) Integer pageNumber,
            @McpToolParam(description = "Page size from 1 to at most 1000, default 10; used from ILM 2.21",
                    required = false) Integer itemsPerPage) {
        return service.listTrustedCertificates(pageNumber, itemsPerPage);
    }

    @McpTool(name = "get_trusted_certificate",
            description = "Get trusted certificate metadata (ILM 2.18+). From ILM 2.21 it shows the purposes "
                    + "(validation, platform) and the platform state with its message.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public String getTrustedCertificate(
            @McpToolParam(description = "Trusted certificate UUID", required = true) String uuid) {
        return service.getTrustedCertificate(uuid);
    }

    @McpTool(name = "add_trusted_certificate",
            description = "Add a trusted certificate (ILM 2.18+). From ILM 2.21 purposes are required: validation "
                    + "makes it a trust anchor for validating inventory certificates, platform makes the platform's "
                    + "services and connectors trust it for TLS and certificate sign-in. Where ILM does not manage "
                    + "platform trust in the deployment, it refuses the whole request when platform is among the "
                    + "purposes. A certificate already trusted is refused, except one whose platform removal is still "
                    + "pending when the add brings a purpose it lacks: platform restores its platform purpose, and "
                    + "adding only validation leaves the removal running. Otherwise this tool cannot change the "
                    + "purposes of a trusted certificate, and list_trusted_certificates shows them. Before ILM 2.21 it "
                    + "adds platform trust only and refuses the validation purpose. Returns metadata only.",
            annotations = @McpTool.McpAnnotations(destructiveHint = false))
    public String addTrustedCertificate(
            @McpToolParam(
                    description = "Base64 encoded file holding one certificate, at most 5 MiB decoded. From ILM 2.21 "
                            + "the upload also needs permission to create certificates, even for a certificate "
                            + "already in the inventory.",
                    required = true) String certificateContent,
            @McpToolParam(
                    description = "JSON array of purposes: validation, platform or both. Required from ILM "
                            + "2.21; before 2.21 only platform is accepted and it can be omitted.",
                    required = false) String purposes) {
        return service.addTrustedCertificate(certificateContent, purposes);
    }

    @McpTool(name = "delete_trusted_certificate",
            description = "Remove a certificate from the trusted store (ILM 2.18+). From ILM 2.21 this removes all "
                    + "its purposes, validation and platform, and the certificate stays in the inventory. Where ILM "
                    + "does not manage platform trust in the deployment, it refuses to remove a certificate trusted "
                    + "for the platform, because the deployment configuration sets that trust.",
            annotations = @McpTool.McpAnnotations(destructiveHint = true))
    public String deleteTrustedCertificate(
            @McpToolParam(description = "Trusted certificate UUID", required = true) String uuid) {
        return service.deleteTrustedCertificate(uuid);
    }
}
