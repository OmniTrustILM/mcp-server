package com.otilm.mcp.service;

public interface TrustService {
    String listTrustedCertificates(Integer pageNumber, Integer itemsPerPage);

    String getTrustedCertificate(String uuid);

    String addTrustedCertificate(String certificateContent, String purposes);

    String deleteTrustedCertificate(String uuid);
}
