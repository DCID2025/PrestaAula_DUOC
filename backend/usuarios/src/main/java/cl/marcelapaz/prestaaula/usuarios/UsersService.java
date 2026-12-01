package cl.marcelapaz.prestaaula.usuarios;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

import cl.marcelapaz.prestaaula.usuarios.UsersController.Availability;
import cl.marcelapaz.prestaaula.usuarios.UsersController.AvailabilityInput;
import cl.marcelapaz.prestaaula.usuarios.UsersController.Session;
import cl.marcelapaz.prestaaula.usuarios.UsersController.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class UsersService implements ApplicationRunner {
    private final JdbcClient db;
    private final boolean demo;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    UsersService(JdbcClient db, @Value("${prestaaula.demo}") boolean demo) {
        this.db = db;
        this.demo = demo;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!demo || db.sql("SELECT COUNT(*) FROM app_user").query(Long.class).single() != 0) {
            return;
        }
        insertUser("Marcela Soto", "cra@marcelapaz.cl", "Cra12345", "ENCARGADO_CRA");
        insertUser("Carlos Rojas", "docente@marcelapaz.cl", "Docente123", "DOCENTE");
        insertUser("Ana Pérez", "docente2@marcelapaz.cl", "Docente123", "DOCENTE");
        insertUser("Luis Fuentes", "utp@marcelapaz.cl", "Utp12345", "JEFE_UTP");
        insertUser("Patricia Mella", "admin@marcelapaz.cl", "Admin12345", "JEFE_ADMIN");
    }

    @Transactional
    Session login(String email, String password) {
        if (email == null || email.length() > 254 || !validPasswordLength(password)) {
            throw new ResponseStatusException(UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        var account = db.sql("SELECT * FROM app_user WHERE email = ?")
                .param(email.strip().toLowerCase(Locale.ROOT))
                .query((row, n) -> new Account(
                        new User(row.getLong("id"), row.getString("name"), row.getString("email"),
                                row.getString("role")),
                        row.getString("password_hash")))
                .optional();
        if (account.isEmpty() || !passwords.matches(password, account.get().passwordHash())) {
            throw new ResponseStatusException(UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        return openSession(account.get().user());
    }

    @Transactional
    Session register(String name, String email, String password) {
        String cleanName = name == null ? "" : name.strip();
        String cleanEmail = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        if (cleanName.length() < 3 || cleanName.length() > 120 || !cleanName.matches("[\\p{L} .'-]+")
                || cleanName.split("\\s+").length < 2) {
            throw new ResponseStatusException(BAD_REQUEST, "Ingresa un nombre y apellido válidos");
        }
        if (cleanEmail.length() > 254 || !cleanEmail.matches("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}")) {
            throw new ResponseStatusException(BAD_REQUEST, "Formato de correo inválido");
        }
        if (!validPasswordLength(password) || password.length() < 8
                || password.chars().noneMatch(Character::isUpperCase)
                || password.chars().noneMatch(Character::isLowerCase)
                || password.chars().noneMatch(Character::isDigit)) {
            throw new ResponseStatusException(BAD_REQUEST, "Usa al menos 8 caracteres con mayúscula, minúscula y número");
        }
        return openSession(insertUser(cleanName, cleanEmail, password, "DOCENTE"));
    }

    User authenticate(String authorization) {
        return db.sql("""
                SELECT u.id, u.name, u.email, u.role
                FROM app_user u JOIN login_session s ON u.id = s.user_id
                WHERE s.token_hash = ? AND s.expires_at > ?
                """)
                .params(tokenHash(authorization), System.currentTimeMillis())
                .query(User.class).optional()
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "La sesión expiró. Inicia sesión nuevamente."));
    }

    void logout(String authorization) {
        db.sql("DELETE FROM login_session WHERE token_hash = ?").param(tokenHash(authorization)).update();
    }

    List<Availability> availability(User user) {
        requireTeacher(user);
        return db.sql("""
                SELECT * FROM teacher_availability WHERE teacher_id = ? ORDER BY day_of_week, start_block
                """).param(user.id()).query(Availability.class).list();
    }

    @Transactional
    Availability addAvailability(User user, AvailabilityInput input) {
        requireTeacher(user);
        if (input.dayOfWeek() < 1 || input.dayOfWeek() > 5 || input.startBlock() < 1
                || input.endBlock() > 8 || input.endBlock() < input.startBlock()) {
            throw new ResponseStatusException(BAD_REQUEST, "Día o bloques horarios inválidos");
        }
        db.sql("SELECT id FROM app_user WHERE id = ? FOR UPDATE").param(user.id()).query(Long.class).single();
        boolean overlaps = db.sql("""
                SELECT COUNT(*) FROM teacher_availability
                WHERE teacher_id = ? AND day_of_week = ? AND start_block <= ? AND end_block >= ?
                """).params(user.id(), input.dayOfWeek(), input.endBlock(), input.startBlock())
                .query(Long.class).single() > 0;
        if (overlaps) {
            throw new ResponseStatusException(CONFLICT, "Se superpone con un tramo ya registrado ese día");
        }
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO teacher_availability (teacher_id, day_of_week, start_block, end_block) VALUES (?, ?, ?, ?)
                """).params(user.id(), input.dayOfWeek(), input.startBlock(), input.endBlock())
                .update(key, "id");
        return new Availability(key.getKey().longValue(), user.id(), input.dayOfWeek(),
                input.startBlock(), input.endBlock());
    }

    void removeAvailability(User user, long id) {
        requireTeacher(user);
        if (db.sql("DELETE FROM teacher_availability WHERE id = ? AND teacher_id = ?")
                .params(id, user.id()).update() == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Tramo de disponibilidad no encontrado");
        }
    }

    private User insertUser(String name, String email, String password, String role) {
        var key = new GeneratedKeyHolder();
        try {
            db.sql("INSERT INTO app_user (name, email, password_hash, role) VALUES (?, ?, ?, ?)")
                    .params(name, email, passwords.encode(password), role).update(key, "id");
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "Este correo ya está registrado");
        }
        return new User(key.getKey().longValue(), name, email, role);
    }

    private Session openSession(User user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long now = System.currentTimeMillis();
        db.sql("DELETE FROM login_session WHERE expires_at <= ?").param(now).update();
        db.sql("INSERT INTO login_session (token_hash, user_id, expires_at) VALUES (?, ?, ?)")
                .params(hash(token), user.id(), now + Duration.ofDays(7).toMillis()).update();
        return new Session(token, user);
    }

    private static String tokenHash(String authorization) {
        if (authorization == null || !authorization.matches("Bearer [A-Za-z0-9_-]{43}")) {
            throw new ResponseStatusException(UNAUTHORIZED, "Inicia sesión para continuar");
        }
        return hash(authorization.substring(7));
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean validPasswordLength(String password) {
        return password != null && !password.isBlank() && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static void requireTeacher(User user) {
        if (!"DOCENTE".equals(user.role())) {
            throw new ResponseStatusException(FORBIDDEN, "Esta acción corresponde al perfil Docente");
        }
    }

    private record Account(User user, String passwordHash) {}
}
