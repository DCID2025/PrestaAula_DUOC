package cl.marcelapaz.prestaaula.recursos;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cl.marcelapaz.prestaaula.recursos.ResourcesController.Equipment;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentInput;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentStatus;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanStatus;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.ReservationInput;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.ReturnCondition;
import cl.marcelapaz.prestaaula.recursos.UsersClient.Actor;
import cl.marcelapaz.prestaaula.recursos.UsersClient.Role;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:recursos-test",
        "prestaaula.eduforal-sync.enabled=false"})
class ResourcesServiceTest {
    private static final Actor CRA = new Actor(1, "Marcela Soto", Role.ENCARGADO_CRA);
    private static final Actor DOCENTE = new Actor(2, "Carlos Rojas", Role.DOCENTE);
    private static final Actor OTRO_DOCENTE = new Actor(3, "Ana Pérez", Role.DOCENTE);
    private static final Actor UTP = new Actor(4, "Luis Fuentes", Role.JEFE_UTP);
    @Autowired ResourcesService resources;
    @Autowired JdbcClient db;
    @Autowired TransactionTemplate transaction;

    @Test
    void actualizaCatalogoRemotoSinDuplicarEquiposNiCambiarLaReserva() throws Exception {
        var response = new AtomicReference<>("""
                {"equipos":[{"id":8001,"nombre":"Equipo remoto","ubicacion":null,"disponible":true}]}
                """);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/equipos", exchange -> {
            byte[] body = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var sync = new EduForalSync(db, transaction, RestClient.builder(),
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/equipos");
            var teacher = new Actor(8001, "Docente de sincronización", Role.DOCENTE);
            sync.refresh();
            Equipment imported = resources.overview(teacher).equipment().stream()
                    .filter(item -> Long.valueOf(8001).equals(item.eduforalId())).findFirst().orElseThrow();
            long loan = resources.reserve(teacher, new ReservationInput(imported.id(), "5° Básico A", today(), 8));

            response.set("""
                    {"equipos":[{"id":8001,"nombre":"Equipo actualizado","ubicacion":"Sala B","disponible":false}]}
                    """);
            sync.refresh();
            response.set("{\"equipos\":[]}");
            sync.refresh();

            var overview = resources.overview(teacher);
            var synced = overview.equipment().stream()
                    .filter(item -> Long.valueOf(8001).equals(item.eduforalId())).toList();
            assertEquals(1, synced.size());
            Equipment updated = synced.get(0);
            assertEquals(imported.id(), updated.id());
            assertEquals("Equipo actualizado", updated.type());
            assertEquals("Sala B", updated.eduforalLocation());
            assertEquals(Boolean.FALSE, updated.eduforalAvailable());
            assertTrue(overview.occupiedSlots().stream().anyMatch(slot -> slot.equipmentId() == imported.id()));
            resources.cancel(teacher, loan);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sincronizaPrestamoInventarioYFotoSegunPermisos() throws Exception {
        long equipment = create("TE-001");
        var request = new ReservationInput(equipment, "5° Básico A", today(), 1);
        assertNull(resources.checkSlot(DOCENTE, equipment, today(), 1));
        long loan = resources.reserve(DOCENTE, request);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> resources.reserve(OTRO_DOCENTE, request)).getStatusCode());
        assertTrue(resources.overview(OTRO_DOCENTE).loans().stream()
                .noneMatch(detail -> detail.loan().id() == loan));
        assertEquals(1, resources.overview(OTRO_DOCENTE).occupiedSlots().stream()
                .filter(slot -> slot.equipmentId() == equipment).count());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> resources.pickup(OTRO_DOCENTE, loan)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> resources.pickup(UTP, loan)).getStatusCode());
        resources.pickup(CRA, loan);
        assertEquals(EquipmentStatus.PRESTADO, find(equipment).status());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> resources.returnLoan(CRA, loan, ReturnCondition.CON_DANOS, "Pantalla dañada", null)).getStatusCode());
        assertEquals(EquipmentStatus.PRESTADO, find(equipment).status());

        byte[] evidence = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xd9};
        var photo = new MockMultipartFile("photo", "evidence.jpg", "image/jpeg", evidence);
        assertTrue(resources.returnLoan(CRA, loan, ReturnCondition.CON_DANOS, "Pantalla dañada", photo));
        assertEquals(EquipmentStatus.MANTENCION, find(equipment).status());
        assertEquals(LoanStatus.DEVUELTA, resources.overview(UTP).loans().stream()
                .filter(detail -> detail.loan().id() == loan).findFirst().orElseThrow().loan().status());
        assertArrayEquals(evidence, resources.photo(UTP, loan));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> resources.photo(OTRO_DOCENTE, loan)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> resources.deleteEquipment(CRA, equipment)).getStatusCode());
    }

    @Test
    void dosEquiposSimultaneosNoDuplicanElBloqueDelDocente() throws Exception {
        long first = create("TE-002");
        long second = create("TE-003");
        var gate = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var left = pool.submit(concurrentReservation(gate, first));
            var right = pool.submit(concurrentReservation(gate, second));
            gate.countDown();
            assertTrue(left.get(8, TimeUnit.SECONDS) ^ right.get(8, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cancelarLiberaElBloqueYEliminacionRespetaHistorial() {
        long equipment = create("TE-004");
        var request = new ReservationInput(equipment, "2° Básico B", today(), 4);
        long first = resources.reserve(DOCENTE, request);
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> resources.cancel(OTRO_DOCENTE, first)).getStatusCode());
        assertNotNull(resources.checkSlot(OTRO_DOCENTE, equipment, today(), 4));
        resources.cancel(DOCENTE, first);
        assertNull(resources.checkSlot(OTRO_DOCENTE, equipment, today(), 4));
        long next = resources.reserve(OTRO_DOCENTE, request);
        resources.cancel(OTRO_DOCENTE, next);
        long unused = create("TE-005");
        resources.saveEquipment(CRA, unused,
                new EquipmentInput("Tablet", "Nueva marca", "TE-005", EquipmentStatus.MANTENCION, "Diagnóstico"));
        assertEquals(EquipmentStatus.MANTENCION, find(unused).status());
        resources.deleteEquipment(CRA, unused);
        assertTrue(resources.overview(CRA).equipment().stream().noneMatch(equipmentItem -> equipmentItem.id() == unused));
    }

    private Callable<Boolean> concurrentReservation(CountDownLatch gate, long equipment) {
        return () -> {
            gate.await();
            try {
                resources.reserve(DOCENTE, new ReservationInput(equipment, "7° Básico B", today(), 8));
                return true;
            } catch (ResponseStatusException ex) {
                assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
                return false;
            }
        };
    }

    private long create(String code) {
        return resources.saveEquipment(CRA, 0, new EquipmentInput("Tablet", "Marca", code, EquipmentStatus.DISPONIBLE, ""));
    }

    private Equipment find(long id) {
        return resources.overview(CRA).equipment().stream().filter(equipment -> equipment.id() == id)
                .findFirst().orElseThrow();
    }

    private static long today() {
        return LocalDate.now(ZoneId.of("America/Santiago")).toEpochDay();
    }
}
