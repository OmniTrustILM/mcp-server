package com.otilm.mcp.service;

import com.otilm.api.model.common.ErrorMessageDto;
import com.otilm.mcp.client.IlmStatusGuidance;
import com.otilm.mcp.security.RequestCredentials;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Turns a tool's work into the text an AI client receives, including failures: invalid input as given, ILM errors as
 * status and message, anything else as a short error line.
 */
public final class ToolResponses {

    private static final String ERROR_PREFIX = "Error ";
    private static final Logger logger = LoggerFactory.getLogger(ToolResponses.class);

    private ToolResponses() {
    }

    public static String run(String action, Supplier<String> body) {
        try {
            return body.get();
        } catch (RuntimeException e) {
            return errorText(action, e);
        }
    }

    public static String errorText(String action, RuntimeException e) {
        // RestClient reads headers and converts bodies after interceptors return. Discard raw failures before logging.
        if (RequestCredentials.isBound()
                && (e instanceof RestClientException || e instanceof InvalidMediaTypeException)) {
            String detail = e instanceof RestClientResponseException ilm
                    ? "ILM answered HTTP " + ilm.getStatusCode().value()
                    : "ILM response could not be read";
            logger.warn("{} while {}", detail, action);
            String guidance = e instanceof RestClientResponseException ilm
                    ? IlmStatusGuidance.of(ilm.getStatusCode().value())
                    : "Check that the MCP server reaches the ILM API.";
            return ERROR_PREFIX + action + ": " + detail + ". " + guidance;
        }
        if (e instanceof IllegalArgumentException) {
            return e.getMessage();
        }
        if (e instanceof RestClientResponseException ilm) {
            logger.warn("ILM answered {} while {}", ilm.getStatusCode().value(), action);
            return ERROR_PREFIX + action + ": ILM answered " + status(ilm) + ilmMessage(ilm);
        }
        logger.error("Error {}", action, e);
        return ERROR_PREFIX + action + ": " + e.getMessage();
    }

    private static String status(RestClientResponseException e) {
        int code = e.getStatusCode().value();
        HttpStatus status = HttpStatus.resolve(code);
        return code + " " + (status != null ? status.getReasonPhrase() : e.getStatusText());
    }

    private static String ilmMessage(RestClientResponseException e) {
        try {
            ErrorMessageDto error = e.getResponseBodyAs(ErrorMessageDto.class);
            if (error != null && error.getMessage() != null && !error.getMessage().isBlank()) {
                return ": " + error.getMessage();
            }
        } catch (RuntimeException notAnErrorMessage) {
            logger.trace("ILM error body is not a single message", notAnErrorMessage);
        }
        try {
            String[] messages = e.getResponseBodyAs(String[].class);
            if (messages != null && messages.length > 0) {
                return ": " + String.join("; ", messages);
            }
        } catch (RuntimeException notAMessageList) {
            logger.trace("ILM error body is not a message list", notAMessageList);
        }
        return "";
    }
}
