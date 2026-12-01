package cl.marcelapaz.prestaaula.recursos;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(name = "prestaaula.eduforal-sync.enabled", havingValue = "true")
class EduForalSync {
    private static final Logger LOG = LoggerFactory.getLogger(EduForalSync.class);
    private final JdbcClient db;
    private final TransactionTemplate transaction;
    private final RestClient client;
    private final String url;

    EduForalSync(JdbcClient db, TransactionTemplate transaction, RestClient.Builder builder,
                 @Value("${prestaaula.eduforal-url}") String url) {
        this.db = db;
        this.transaction = transaction;
        this.url = url;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(4));
        client = builder.requestFactory(factory).build();
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(initialDelayString = "${prestaaula.eduforal-sync.interval-ms}",
               fixedDelayString = "${prestaaula.eduforal-sync.interval-ms}")
    public synchronized void refresh() {
        try {
            Catalog catalog = client.get().uri(url).retrieve().body(Catalog.class);
            if (catalog == null || !valid(catalog.equipos())) {
                LOG.warn("EduForal devolvió un catálogo inválido. Se conserva la última sincronización.");
                return;
            }
            transaction.executeWithoutResult(status -> catalog.equipos().forEach(this::save));
        } catch (RestClientException | DataAccessException ex) {
            LOG.warn("No se pudo sincronizar EduForal. Se conserva el inventario actual.", ex);
        }
    }

    private boolean valid(List<RemoteEquipment> equipment) {
        if (equipment == null) {
            return false;
        }
        var ids = new HashSet<Long>();
        return equipment.stream().allMatch(item -> item != null && item.id() > 0 && ids.add(item.id())
                && item.nombre() != null && !item.nombre().isBlank() && item.nombre().strip().length() <= 120
                && item.disponible() != null && (item.ubicacion() == null || item.ubicacion().length() <= 255));
    }

    private void save(RemoteEquipment item) {
        String name = item.nombre().strip();
        int updated = db.sql("""
                UPDATE equipment SET type = ?, eduforal_location = ?, eduforal_available = ?
                WHERE eduforal_id = ?
                """).params(name, item.ubicacion(), item.disponible(), item.id()).update();
        if (updated == 0) {
            String code = String.format(Locale.ROOT, "EF-%04d", item.id());
            db.sql("""
                    INSERT INTO equipment (type, brand, internal_code, status, notes,
                                           eduforal_id, eduforal_location, eduforal_available)
                    VALUES (?, 'Sin marca registrada', ?, 'DISPONIBLE', '', ?, ?, ?)
                    """).params(name, code, item.id(), item.ubicacion(), item.disponible()).update();
        }
    }

    record Catalog(List<RemoteEquipment> equipos) {}
    record RemoteEquipment(long id, String nombre, Boolean disponible, String ubicacion) {}
}
