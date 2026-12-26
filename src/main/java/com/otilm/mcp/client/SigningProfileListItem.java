package com.otilm.mcp.client;

import com.otilm.api.model.client.signing.profile.scheme.SigningScheme;
import com.otilm.api.model.core.signing.SigningProtocol;
import java.util.List;

/** A listed signing profile. The workflow type is text, so a type a later ILM adds still lists. */
public record SigningProfileListItem(String uuid, String name, String description, int version,
        SigningScheme signingScheme, String signingWorkflowType, boolean enabled,
        List<SigningProtocol> enabledProtocols) {
}
