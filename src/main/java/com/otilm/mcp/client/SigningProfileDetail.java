package com.otilm.mcp.client;

import com.otilm.api.model.client.attribute.ResponseAttribute;
import com.otilm.api.model.client.signing.profile.record.SigningRecordPolicyDto;
import com.otilm.api.model.client.signing.profile.scheme.SigningSchemeDto;
import com.otilm.api.model.core.signing.SigningProtocol;
import java.util.List;

/** A signing profile. The workflow type is text, so a type a later ILM adds still shows. */
public record SigningProfileDetail(String uuid, String name, String description, int version, boolean enabled,
        List<SigningProtocol> enabledProtocols, SigningSchemeDto signingScheme, Workflow workflow,
        SigningRecordPolicyDto recordPolicy, List<ResponseAttribute> customAttributes) {

    public record Workflow(String type) {
    }
}
