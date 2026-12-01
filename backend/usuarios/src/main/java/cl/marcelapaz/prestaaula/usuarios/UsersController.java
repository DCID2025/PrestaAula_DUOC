package cl.marcelapaz.prestaaula.usuarios;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class UsersController {
    private final UsersService users;

    UsersController(UsersService users) {
        this.users = users;
    }

    @PostMapping("/auth/login")
    Session login(@RequestBody Credentials request) {
        return users.login(request.email(), request.password());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    Session register(@RequestBody Registration request) {
        return users.register(request.name(), request.email(), request.password());
    }

    @DeleteMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        users.logout(authorization);
    }

    @GetMapping("/users/me")
    User me(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return users.authenticate(authorization);
    }

    @GetMapping("/availability")
    List<Availability> availability(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return users.availability(users.authenticate(authorization));
    }

    @PostMapping("/availability")
    @ResponseStatus(HttpStatus.CREATED)
    Availability addAvailability(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody AvailabilityInput request) {
        return users.addAvailability(users.authenticate(authorization), request);
    }

    @DeleteMapping("/availability/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeAvailability(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        users.removeAvailability(users.authenticate(authorization), id);
    }

    record Credentials(String email, String password) {}
    record Registration(String name, String email, String password) {}
    record User(long id, String name, String email, String role) {}
    record Session(String token, User user) {}
    record Availability(long id, long teacherId, int dayOfWeek, int startBlock, int endBlock) {}
    record AvailabilityInput(int dayOfWeek, int startBlock, int endBlock) {}
}
