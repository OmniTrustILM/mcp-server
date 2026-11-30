package com.otilm.mcp.client;

/**
 * Tells the caller what to do about an ILM error status when ILM's own message is withheld.
 */
public final class IlmStatusGuidance {

    private IlmStatusGuidance() {
    }

    public static String of(int status) {
        return switch (status) {
            case 400 -> "ILM refused the input; check the parameters against the tool description and the "
                    + "provider attribute schema.";
            case 401 -> "ILM did not accept the credentials; sign in again.";
            case 403 -> "The ILM user lacks permission for this operation; ask an ILM administrator for access.";
            case 404 -> "ILM has no such object; find its UUID with the matching search or list tool.";
            case 409 -> "The request conflicts with existing data, such as an object with the same name; check what "
                    + "already exists in ILM and change the request.";
            case 412 -> "The object changed since it was read; read it again and retry.";
            case 422 -> "ILM could not apply the request; check the values and the object's dependencies.";
            case 429 -> "ILM is limiting requests; wait and retry.";
            default -> status >= 500
                    ? "ILM failed to process the request; retry later or check the ILM server logs."
                    : "Check the request and the ILM server.";
        };
    }
}
