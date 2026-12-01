package cl.marcelapaz.prestaaula.recursos;

import java.io.IOException;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class ResourcesController {
    private final ResourcesService resources;
    private final UsersClient users;

    ResourcesController(ResourcesService resources, UsersClient users) {
        this.resources = resources;
        this.users = users;
    }

    @GetMapping("/overview")
    Overview overview(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return resources.overview(users.authenticate(authorization));
    }

    @PostMapping("/equipment")
    @ResponseStatus(HttpStatus.CREATED)
    SavedId createEquipment(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody EquipmentInput input) {
        return new SavedId(resources.saveEquipment(users.authenticate(authorization), 0L, input));
    }

    @PutMapping("/equipment/{id}")
    SavedId updateEquipment(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id, @RequestBody EquipmentInput input) {
        return new SavedId(resources.saveEquipment(users.authenticate(authorization), id, input));
    }

    @DeleteMapping("/equipment/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteEquipment(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        resources.deleteEquipment(users.authenticate(authorization), id);
    }

    @GetMapping("/loans/slot")
    Slot checkSlot(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam long equipmentId, @RequestParam long date, @RequestParam int block) {
        return new Slot(resources.checkSlot(users.authenticate(authorization), equipmentId, date, block));
    }

    @PostMapping("/loans")
    @ResponseStatus(HttpStatus.CREATED)
    SavedId reserve(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody ReservationInput input) {
        return new SavedId(resources.reserve(users.authenticate(authorization), input));
    }

    @PatchMapping("/loans/{id}/pickup")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void pickup(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                @PathVariable long id) {
        resources.pickup(users.authenticate(authorization), id);
    }

    @PostMapping(value = "/loans/{id}/return", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ReturnResult returnLoan(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                            @PathVariable long id, @RequestParam ReturnCondition condition,
                            @RequestParam(defaultValue = "") String observations,
                            @RequestParam(required = false) MultipartFile photo) throws IOException {
        return new ReturnResult(resources.returnLoan(users.authenticate(authorization), id, condition, observations, photo));
    }

    @DeleteMapping("/loans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                @PathVariable long id) {
        resources.cancel(users.authenticate(authorization), id);
    }

    @GetMapping(value = "/loans/{id}/photo", produces = MediaType.IMAGE_JPEG_VALUE)
    ResponseEntity<byte[]> photo(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long id) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff").body(resources.photo(users.authenticate(authorization), id));
    }

    record Equipment(long id, String type, String brand, String internalCode, EquipmentStatus status, String notes,
                     Long eduforalId, String eduforalLocation, Boolean eduforalAvailable) {}
    record EquipmentInput(String type, String brand, String internalCode, EquipmentStatus status, String notes) {}
    record ReservationInput(long equipmentId, String course, long dateEpochDay, int block) {}
    record SavedId(long id) {}
    record Slot(String message) {}
    record ReturnResult(boolean incident) {}
    record OccupiedSlot(long equipmentId, long dateEpochDay, int block) {}
    record Overview(List<Equipment> equipment, List<LoanDetail> loans, List<OccupiedSlot> occupiedSlots) {}
    record LoanDetail(Loan loan, String equipmentType, String equipmentBrand, String equipmentCode, String teacherName) {}
    record Loan(long id, long equipmentId, long teacherId, String course, long dateEpochDay, int block,
                LoanStatus status, long createdAt, Long pickedUpAt, Long returnedAt,
                ReturnCondition returnCondition, String observations, String photoPath) {}

    enum EquipmentStatus { DISPONIBLE, PRESTADO, MANTENCION }
    enum LoanStatus { RESERVADA, RETIRADA, DEVUELTA, CANCELADA }
    enum ReturnCondition { BUEN_ESTADO, CON_DANOS, INCOMPLETO }
}
