package cl.marcelapaz.prestaaula.recursos;

import static cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentStatus.DISPONIBLE;
import static cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentStatus.MANTENCION;
import static cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentStatus.PRESTADO;
import static cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanStatus.CANCELADA;
import static cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanStatus.DEVUELTA;
import static cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanStatus.RESERVADA;
import static cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanStatus.RETIRADA;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import cl.marcelapaz.prestaaula.recursos.ResourcesController.Equipment;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentInput;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.EquipmentStatus;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.Loan;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanDetail;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.LoanStatus;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.OccupiedSlot;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.Overview;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.ReservationInput;
import cl.marcelapaz.prestaaula.recursos.ResourcesController.ReturnCondition;
import cl.marcelapaz.prestaaula.recursos.UsersClient.Actor;
import cl.marcelapaz.prestaaula.recursos.UsersClient.Role;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class ResourcesService implements ApplicationRunner {
    private static final ZoneId SCHOOL_ZONE = ZoneId.of("America/Santiago");
    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String ACTIVE = "status IN ('RESERVADA','RETIRADA')";
    private final JdbcClient db;
    private final boolean demo;

    ResourcesService(JdbcClient db, @Value("${prestaaula.demo}") boolean demo) {
        this.db = db;
        this.demo = demo;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!demo || db.sql("SELECT COUNT(*) FROM demo_seed").query(Long.class).single() != 0) {
            return;
        }
        if (db.sql("SELECT COUNT(*) FROM equipment").query(Long.class).single() == 0) {
            for (String[] entry : List.of(
                    new String[]{"Notebook", "Lenovo", "NB-001"}, new String[]{"Notebook", "HP", "NB-002"},
                    new String[]{"Notebook", "Acer", "NB-003"}, new String[]{"Tablet", "Samsung", "TB-001"},
                    new String[]{"Tablet", "Samsung", "TB-002"}, new String[]{"Proyector", "Epson", "PY-001"},
                    new String[]{"Proyector", "BenQ", "PY-002"}, new String[]{"Cable HDMI", "Genérico", "CH-001"})) {
                insertEquipment(entry[0], entry[1], entry[2], "");
            }
        }
        db.sql("INSERT INTO demo_seed (id) VALUES (1)").update();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Overview overview(Actor actor) {
        List<Equipment> equipment = db.sql("SELECT * FROM equipment ORDER BY type, internal_code")
                .query(Equipment.class).list();
        var query = db.sql("""
                SELECT l.id, l.equipment_id, l.teacher_id, l.course, l.date_epoch_day, l.block, l.status,
                       l.created_at, l.picked_up_at, l.returned_at, l.return_condition, l.observations,
                       l.photo IS NOT NULL AS has_photo, e.type, e.brand, e.internal_code, l.teacher_name
                FROM loan l JOIN equipment e ON e.id = l.equipment_id
                """ + (actor.teacher() ? " WHERE l.teacher_id = ? " : "")
                + " ORDER BY l.date_epoch_day DESC, l.block DESC, l.id DESC");
        if (actor.teacher()) {
            query.param(actor.id());
        }
        List<LoanDetail> loans = query.query(this::readLoanDetail).list();
        List<OccupiedSlot> occupied = db.sql("""
                SELECT equipment_id, date_epoch_day, block FROM loan
                WHERE date_epoch_day BETWEEN ? AND ? AND
                """ + ACTIVE).params(today(), today() + 60).query(OccupiedSlot.class).list();
        return new Overview(equipment, loans, occupied);
    }

    @Transactional
    long saveEquipment(Actor actor, long id, EquipmentInput input) {
        requireCra(actor);
        String type = clean(input.type());
        String brand = clean(input.brand());
        String code = clean(input.internalCode()).toUpperCase(Locale.ROOT);
        String notes = clean(input.notes());
        if (type.isEmpty() || type.length() > 120 || brand.length() < 2 || brand.length() > 30
                || !code.matches("[A-Z]{2}-[0-9]{3}|EF-[0-9]{4,19}") || notes.length() > 120) {
            throw new ResponseStatusException(BAD_REQUEST, "Revisa el tipo, marca, código interno y observaciones");
        }
        try {
            if (id == 0) {
                if (type.length() > 30) {
                    throw new ResponseStatusException(BAD_REQUEST, "El tipo de equipo admite hasta 30 caracteres");
                }
                if (code.startsWith("EF-")) {
                    throw new ResponseStatusException(BAD_REQUEST, "El prefijo EF está reservado para EduForal");
                }
                return insertEquipment(type, brand, code, notes);
            }
            Equipment current = equipment(id, true);
            if (current.eduforalId() == null && type.length() > 30) {
                throw new ResponseStatusException(BAD_REQUEST, "El tipo de equipo admite hasta 30 caracteres");
            }
            if (!code.equals(current.internalCode())
                    && (current.eduforalId() != null || code.startsWith("EF-"))) {
                throw new ResponseStatusException(BAD_REQUEST, "El código sincronizado con EduForal es fijo");
            }
            EquipmentStatus status = current.status() == PRESTADO || input.status() == null
                    ? current.status() : input.status();
            if (status == PRESTADO && current.status() != PRESTADO) {
                throw new ResponseStatusException(BAD_REQUEST, "El estado prestado se asigna al registrar un retiro");
            }
            db.sql("""
                    UPDATE equipment SET type = ?, brand = ?, internal_code = ?, status = ?, notes = ? WHERE id = ?
                    """).params(current.eduforalId() == null ? type : current.type(), brand, code, status.name(), notes, id).update();
            return id;
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "El código " + code + " ya existe en el inventario");
        }
    }

    @Transactional
    void deleteEquipment(Actor actor, long id) {
        requireCra(actor);
        if (equipment(id, true).eduforalId() != null) {
            throw new ResponseStatusException(CONFLICT, "El equipo pertenece al catálogo sincronizado con EduForal");
        }
        if (db.sql("SELECT COUNT(*) FROM loan WHERE equipment_id = ?").param(id).query(Long.class).single() > 0) {
            throw new ResponseStatusException(CONFLICT, "El equipo tiene historial de préstamos y debe permanecer en el inventario");
        }
        db.sql("DELETE FROM equipment WHERE id = ?").param(id).update();
    }

    String checkSlot(Actor actor, long equipmentId, long date, int block) {
        requireTeacher(actor);
        validateSlot(date, block);
        return slotConflict(equipment(equipmentId, false), actor.id(), date, block);
    }

    @Transactional
    long reserve(Actor actor, ReservationInput input) {
        requireTeacher(actor);
        validateSlot(input.dateEpochDay(), input.block());
        String course = clean(input.course());
        if (course.length() < 2 || course.length() > 30) {
            throw new ResponseStatusException(BAD_REQUEST, "Ingresa un curso de 2 a 30 caracteres");
        }
        Equipment equipment = equipment(input.equipmentId(), true);
        String conflict = slotConflict(equipment, actor.id(), input.dateEpochDay(), input.block());
        if (conflict != null) {
            throw new ResponseStatusException(CONFLICT, conflict);
        }
        var key = new GeneratedKeyHolder();
        try {
            db.sql("""
                    INSERT INTO loan (equipment_id, teacher_id, teacher_name, course, date_epoch_day, block, status, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, 'RESERVADA', ?)
                    """).params(equipment.id(), actor.id(), actor.name(), course, input.dateEpochDay(), input.block(),
                            System.currentTimeMillis()).update(key, "id");
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "Ya tienes otra reserva en ese mismo bloque");
        }
        return key.getKey().longValue();
    }

    @Transactional
    void pickup(Actor actor, long id) {
        Loan loan = loanForAction(actor, id);
        if (loan.status() == RETIRADA) {
            return;
        }
        requireStatus(loan, RESERVADA, "Solo se pueden retirar reservas activas");
        if (loan.dateEpochDay() > today()) {
            throw new ResponseStatusException(CONFLICT, "El retiro se habilita desde el día de la reserva ("
                    + LocalDate.ofEpochDay(loan.dateEpochDay()).format(DISPLAY_DATE) + ")");
        }
        Equipment equipment = equipment(loan.equipmentId(), true);
        if (equipment.status() != DISPONIBLE) {
            throw new ResponseStatusException(CONFLICT, equipment.status() == MANTENCION
                    ? "El equipo está en mantención" : "El equipo aún no ha sido devuelto por el responsable anterior");
        }
        db.sql("UPDATE loan SET status = 'RETIRADA', picked_up_at = ? WHERE id = ?")
                .params(System.currentTimeMillis(), id).update();
        changeEquipmentStatus(equipment.id(), PRESTADO);
    }

    @Transactional
    boolean returnLoan(Actor actor, long id, ReturnCondition condition, String observations, MultipartFile photo)
            throws IOException {
        Loan loan = loanForAction(actor, id);
        if (loan.status() == DEVUELTA) {
            return loan.returnCondition() != ReturnCondition.BUEN_ESTADO;
        }
        requireStatus(loan, RETIRADA, "Solo se pueden devolver equipos que fueron retirados");
        String notes = clean(observations);
        boolean incident = condition != ReturnCondition.BUEN_ESTADO;
        if (notes.length() > 200 || (incident && notes.length() < 10)) {
            throw new ResponseStatusException(BAD_REQUEST, "Ingresa una descripción de 10 a 200 caracteres para la incidencia");
        }
        byte[] evidence = readPhoto(photo, condition == ReturnCondition.CON_DANOS);
        equipment(loan.equipmentId(), true);
        db.sql("""
                UPDATE loan SET status = 'DEVUELTA', returned_at = ?, return_condition = ?, observations = ?, photo = ?
                WHERE id = ?
                """).param(1, System.currentTimeMillis()).param(2, condition.name()).param(3, notes)
                .param(4, evidence, java.sql.Types.BLOB).param(5, id).update();
        changeEquipmentStatus(loan.equipmentId(), incident ? MANTENCION : DISPONIBLE);
        return incident;
    }

    @Transactional
    void cancel(Actor actor, long id) {
        Loan loan = loanForAction(actor, id);
        if (loan.status() == CANCELADA) {
            return;
        }
        requireStatus(loan, RESERVADA, "Solo se pueden cancelar reservas pendientes de retiro");
        db.sql("UPDATE loan SET status = 'CANCELADA' WHERE id = ?").param(id).update();
    }

    byte[] photo(Actor actor, long id) {
        var query = db.sql("SELECT photo FROM loan WHERE id = ? AND photo IS NOT NULL"
                + (actor.teacher() ? " AND teacher_id = ?" : "")).param(id);
        if (actor.teacher()) {
            query.param(actor.id());
        }
        return query.query((row, number) -> row.getBytes(1)).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Fotografía no encontrada"));
    }

    private String slotConflict(Equipment equipment, long teacherId, long date, int block) {
        if (equipment.status() == MANTENCION) {
            return "El equipo está en mantención y no se puede reservar";
        }
        if (equipment.status() == PRESTADO && date == today()) {
            return "El equipo todavía está prestado y no puede reservarse hoy";
        }
        boolean busy = db.sql("SELECT COUNT(*) FROM loan WHERE equipment_id = ? AND date_epoch_day = ? AND block = ? AND "
                + ACTIVE).params(equipment.id(), date, block).query(Long.class).single() > 0;
        if (busy) {
            return "Este equipo ya está reservado en ese bloque";
        }
        busy = db.sql("SELECT COUNT(*) FROM loan WHERE teacher_id = ? AND date_epoch_day = ? AND block = ? AND "
                + ACTIVE).params(teacherId, date, block).query(Long.class).single() > 0;
        return busy ? "Ya tienes otra reserva en ese mismo bloque" : null;
    }

    private long insertEquipment(String type, String brand, String code, String notes) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO equipment (type, brand, internal_code, status, notes) VALUES (?, ?, ?, 'DISPONIBLE', ?)
                """).params(type, brand, code, notes).update(key, "id");
        return key.getKey().longValue();
    }

    private Equipment equipment(long id, boolean lock) {
        return db.sql("SELECT * FROM equipment WHERE id = ?" + (lock ? " FOR UPDATE" : ""))
                .param(id).query(Equipment.class).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Equipo no encontrado"));
    }

    private void changeEquipmentStatus(long id, EquipmentStatus status) {
        db.sql("UPDATE equipment SET status = ? WHERE id = ?").params(status.name(), id).update();
    }

    private Loan loanForAction(Actor actor, long id) {
        if (actor.role() != Role.ENCARGADO_CRA && !actor.teacher()) {
            throw new ResponseStatusException(FORBIDDEN, "Esta acción requiere un docente o el encargado CRA");
        }
        var query = db.sql("""
                SELECT id, equipment_id, teacher_id, course, date_epoch_day, block, status, created_at, picked_up_at,
                       returned_at, return_condition, observations, photo IS NOT NULL AS has_photo
                FROM loan WHERE id = ?
                """ + (actor.teacher() ? " AND teacher_id = ?" : "") + " FOR UPDATE").param(id);
        if (actor.teacher()) {
            query.param(actor.id());
        }
        return query.query((row, number) -> readLoan(row)).optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Préstamo no encontrado"));
    }

    private LoanDetail readLoanDetail(ResultSet row, int number) throws SQLException {
        return new LoanDetail(readLoan(row), row.getString("type"), row.getString("brand"),
                row.getString("internal_code"), row.getString("teacher_name"));
    }

    private Loan readLoan(ResultSet row) throws SQLException {
        long id = row.getLong("id");
        String condition = row.getString("return_condition");
        return new Loan(id, row.getLong("equipment_id"), row.getLong("teacher_id"), row.getString("course"),
                row.getLong("date_epoch_day"), row.getInt("block"), LoanStatus.valueOf(row.getString("status")),
                row.getLong("created_at"), row.getObject("picked_up_at", Long.class),
                row.getObject("returned_at", Long.class), condition == null ? null : ReturnCondition.valueOf(condition),
                row.getString("observations"), row.getBoolean("has_photo") ? "api/loans/" + id + "/photo" : null);
    }

    private static byte[] readPhoto(MultipartFile photo, boolean required) throws IOException {
        if (photo == null || photo.isEmpty()) {
            if (required) {
                throw new ResponseStatusException(BAD_REQUEST, "Debes adjuntar una fotografía del daño");
            }
            return null;
        }
        byte[] bytes = photo.getBytes();
        if (bytes.length < 4 || (bytes[0] & 255) != 255 || (bytes[1] & 255) != 216 || (bytes[2] & 255) != 255) {
            throw new ResponseStatusException(BAD_REQUEST, "La fotografía debe estar en formato JPEG");
        }
        return bytes;
    }

    private static void validateSlot(long date, int block) {
        long today = today();
        if (date < today || date > today + 60 || block < 1 || block > 8) {
            throw new ResponseStatusException(BAD_REQUEST, "La fecha debe estar entre hoy y 60 días y el bloque entre 1 y 8");
        }
    }

    private static long today() {
        return LocalDate.now(SCHOOL_ZONE).toEpochDay();
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private static void requireTeacher(Actor actor) {
        if (!actor.teacher()) {
            throw new ResponseStatusException(FORBIDDEN, "Solo un docente puede reservar equipos");
        }
    }

    private static void requireCra(Actor actor) {
        if (actor.role() != Role.ENCARGADO_CRA) {
            throw new ResponseStatusException(FORBIDDEN, "Solo el encargado CRA puede modificar el inventario");
        }
    }

    private static void requireStatus(Loan loan, LoanStatus status, String message) {
        if (loan.status() != status) {
            throw new ResponseStatusException(CONFLICT, message);
        }
    }
}
