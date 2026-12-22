package cn.dragonfruit.growth.account;

import cn.dragonfruit.growth.api.Page;
import cn.dragonfruit.growth.api.Reply;
import cn.dragonfruit.growth.plant.PublicGrowth;
import cn.dragonfruit.growth.security.Actor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.validation.Valid;
import java.io.IOException;

@RestController
@RequestMapping("/api")
public class AccountController {
    private final AccountService accounts;
    private final AdminAccounts admin;
    private final Avatars avatars;
    private final PublicGrowth publicGrowth;

    public AccountController(AccountService accounts, AdminAccounts admin, Avatars avatars, PublicGrowth publicGrowth) {
        this.accounts = accounts;
        this.admin = admin;
        this.avatars = avatars;
        this.publicGrowth = publicGrowth;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Reply register(@Valid @RequestBody AccountInput.Register input) {
        return Reply.ok(accounts.register(input));
    }

    @PostMapping("/auth/login")
    public ResponseEntity<Reply> login(@Valid @RequestBody AccountInput.Login input) {
        return privateResult(accounts.login(input));
    }

    @GetMapping({"/auth/session", "/me"})
    public Reply session(@AuthenticationPrincipal Actor actor) {
        return Reply.ok(accounts.profile(actor.id()));
    }

    @PostMapping("/auth/logout")
    public Reply logout(@AuthenticationPrincipal Actor actor) {
        return Reply.ok(accounts.logout(actor));
    }

    @PatchMapping("/me")
    public Reply edit(@AuthenticationPrincipal Actor actor, @Valid @RequestBody AccountInput.Profile input) {
        return Reply.ok(accounts.edit(actor, input));
    }

    @PatchMapping("/me/contacts")
    public Reply contacts(@AuthenticationPrincipal Actor actor, @Valid @RequestBody AccountInput.Contacts input) {
        return Reply.ok(accounts.contacts(actor, input));
    }

    @PostMapping("/me/password")
    public Reply password(@AuthenticationPrincipal Actor actor, @Valid @RequestBody AccountInput.Password input) {
        return Reply.ok(accounts.password(actor, input));
    }

    @GetMapping("/me/avatar")
    public ResponseEntity<FileSystemResource> avatar(@AuthenticationPrincipal Actor actor) {
        return avatars.download(actor);
    }

    @PostMapping("/me/avatar")
    public Reply upload(@AuthenticationPrincipal Actor actor, @RequestPart MultipartFile file) throws IOException {
        return Reply.ok(avatars.upload(actor, file));
    }

    @DeleteMapping("/me/avatar")
    public Reply resetAvatar(@AuthenticationPrincipal Actor actor) {
        return Reply.ok(avatars.reset(actor));
    }

    @GetMapping("/public-growth/sample-image")
    public ResponseEntity<FileSystemResource> sampleImage() {
        return avatars.sample();
    }

    @GetMapping("/public-growth/batches/{id}/sample-image")
    public ResponseEntity<FileSystemResource> batchSampleImage(@PathVariable long id) {
        var row = publicGrowth.sample(id);
        return avatars.sample((String) row.get("cover_image_path"), (String) row.get("cultivar_name"));
    }

    @GetMapping("/admin/users")
    public Reply users(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize,
                       @RequestParam(required = false) String keyword, @RequestParam(required = false) String roleCode,
                       @RequestParam(required = false) Boolean enabled) {
        return Reply.ok(admin.list(new Page(page, pageSize), keyword, roleCode, enabled));
    }

    @GetMapping("/admin/users/{id}")
    public Reply user(@PathVariable long id) {
        return Reply.ok(admin.detail(id));
    }

    @PostMapping("/admin/users")
    public ResponseEntity<Reply> create(@AuthenticationPrincipal Actor actor, @Valid @RequestBody AccountInput.NewUser input) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(Reply.ok(admin.create(actor, input)));
    }

    @PatchMapping("/admin/users/{id}")
    public Reply editUser(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody AccountInput.EditUser input) {
        return Reply.ok(admin.edit(actor, id, input));
    }

    @PostMapping("/admin/users/{id}/change-role")
    public Reply role(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody AccountInput.Role input) {
        return Reply.ok(admin.role(actor, id, input));
    }

    @PostMapping("/admin/users/{id}/change-status")
    public Reply status(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody AccountInput.Status input) {
        return Reply.ok(admin.status(actor, id, input));
    }

    @PostMapping("/admin/users/{id}/reset-password")
    public ResponseEntity<Reply> reset(@AuthenticationPrincipal Actor actor, @PathVariable long id, @Valid @RequestBody AccountInput.Reset input) {
        return privateResult(admin.reset(actor, id, input));
    }

    private ResponseEntity<Reply> privateResult(Object result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Reply.ok(result));
    }
}
