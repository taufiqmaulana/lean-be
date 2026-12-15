package dev.mcoder.lean.common;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/** Sends errors as `{ "message": "..." }`, which the frontend shows to the user. */
class ErrorMapper {

    record Error(String message) {}

    @ServerExceptionMapper
    Response badInput(IllegalArgumentException e) {
        return body(Response.Status.BAD_REQUEST.getStatusCode(), e.getMessage());
    }

    @ServerExceptionMapper
    Response webError(WebApplicationException e) {
        var response = e.getResponse();
        if (response.hasEntity()) return response;
        return body(response.getStatus(), e.getMessage());
    }

    private static Response body(int status, String message) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(new Error(message)).build();
    }
}
