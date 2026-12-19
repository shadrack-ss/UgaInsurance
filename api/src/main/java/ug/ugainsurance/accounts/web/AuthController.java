package ug.ugainsurance.accounts.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.accounts.ClientAuth;
import ug.ugainsurance.accounts.ClientAuth.Device;
import ug.ugainsurance.accounts.ClientAuth.Names;
import ug.ugainsurance.accounts.ClientAuth.Session;
import ug.ugainsurance.accounts.SmsCodes;
import ug.ugainsurance.privacy.Consents;

/** Client sign-up and log-in (SDD 3.4.1). Every path here works without a token. */
@RestController
@RequestMapping("/v1/auth")
@Tag(name = "Client sign-in")
class AuthController {

    record CodeRequest(String phone, String purpose) {
    }

    record CodeCheck(String phone, String purpose, String code) {
    }

    record Ticket(String ticket, long expiresIn) {
    }

    record Registration(String ticket, String firstName, String middleName, String surname, String language,
                        String pin, String deviceId, String platform, Consents.Choices consent) {
    }

    record PinLogin(String phone, String pin, String deviceId, String platform, String ticket) {
    }

    record PinReset(String ticket, String pin, String deviceId, String platform) {
    }

    record Refresh(String refreshToken, String deviceId) {
    }

    private final SmsCodes codes;
    private final ClientAuth auth;

    AuthController(SmsCodes codes, ClientAuth auth) {
        this.codes = codes;
        this.auth = auth;
    }

    @PostMapping("/otp")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Send a 6-digit SMS code. purpose: register, new_device or reset_pin")
    SmsCodes.Sent sendCode(@RequestBody CodeRequest body, jakarta.servlet.http.HttpServletRequest request) {
        return codes.send(body.phone(), body.purpose(), request.getRemoteAddr());
    }

    @PostMapping("/otp/verify")
    @Operation(summary = "Check the SMS code; returns a 10-minute ticket for the next step")
    Ticket verify(@RequestBody CodeCheck body) {
        return new Ticket(codes.verify(body.phone(), body.purpose(), body.code()), 600);
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Finish sign-up: names, PIN and consents, with a register ticket")
    Session register(@RequestBody Registration body) {
        return auth.register(body.ticket(), new Names(body.firstName(), body.middleName(), body.surname()),
                body.language(), body.pin(), body.consent() == null ? new Consents.Choices(null, false, false, false, false) : body.consent(),
                new Device(body.deviceId(), body.platform()));
    }

    @PostMapping("/pin")
    @Operation(summary = "Log in with phone and PIN; a new phone also needs a new_device ticket")
    Session logIn(@RequestBody PinLogin body) {
        return auth.logIn(body.phone(), body.pin(), new Device(body.deviceId(), body.platform()), body.ticket());
    }

    @PostMapping("/pin/reset")
    @Operation(summary = "Choose a new PIN with a reset_pin ticket; other sessions end")
    Session resetPin(@RequestBody PinReset body) {
        return auth.resetPin(body.ticket(), body.pin(), new Device(body.deviceId(), body.platform()));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Swap a refresh token for a new session (the old token stops working)")
    Session refresh(@RequestBody Refresh body) {
        return auth.refresh(body.refreshToken(), body.deviceId());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "End this session")
    void logOut(@RequestBody Refresh body) {
        auth.logOut(body.refreshToken());
    }
}
