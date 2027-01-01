package com.otilm.mcp.client;

import com.otilm.api.model.common.NameAndUuidDto;
import com.otilm.api.model.core.signing.SigningProtocol;
import java.time.Instant;
import java.util.List;

/** A listed signing record. It refers to its profile by name alone, so every workflow type lists. */
public record SigningRecordListItem(String uuid, String name, NameAndUuidDto signingProfile, SigningProtocol protocol,
        Instant signingTime, List<String> timestampTokenSerialNumbers) {
}
