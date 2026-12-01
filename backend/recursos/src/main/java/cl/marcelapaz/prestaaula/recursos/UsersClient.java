package cl.marcelapaz.prestaaula.recursos;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
class UsersClient {
    private final RestClient client;

    UsersClient(RestClient.Builder builder, @Value("${prestaaula.usuarios-url}") String url) {
        var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(4));
        client = builder.baseUrl(url).requestFactory(factory).build();
    }

    Actor authenticate(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Inicia sesión para continuar");
        }
        try {
            Actor actor = client.get().uri("/api/users/me").header(HttpHeaders.AUTHORIZATION, authorization)
                    .retrieve().body(Actor.class);
            if (actor == null || actor.id() <= 0 || actor.name() == null || actor.role() == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Servicio de usuarios no disponible");
            }
            return actor;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "La sesión expiró. Inicia sesión nuevamente.");
            }
            throw unavailable(ex);
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
    }

    private ResponseStatusException unavailable(RestClientException ex) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Servicio de usuarios no disponible", ex);
    }

    record Actor(long id, String name, Role role) {
        boolean teacher() {
            return role == Role.DOCENTE;
        }
    }

    enum Role {
        DOCENTE, ENCARGADO_CRA, JEFE_UTP, JEFE_ADMIN
    }
}
