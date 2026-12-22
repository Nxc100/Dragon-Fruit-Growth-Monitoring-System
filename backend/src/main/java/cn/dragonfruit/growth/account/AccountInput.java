package cn.dragonfruit.growth.account;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

public final class AccountInput {
    private AccountInput() {}

    public record Register(String phone, String email, @NotBlank String nickname,
                           @NotBlank String password, @NotBlank String confirmPassword) {}
    public record Login(@NotBlank String identifier, @NotBlank String password) {}
    public record Profile(@NotBlank String nickname) {}
    public record Contacts(String phone, String email, @NotBlank String currentPassword) {}
    public record Password(@NotBlank String currentPassword, @NotBlank String newPassword, @NotBlank String confirmPassword) {}
    public record NewUser(String phone, String email, @NotBlank String nickname, @NotBlank String roleCode) {}
    public record EditUser(@NotBlank String nickname, @NotNull Long expectedVersion) {}
    public record Role(@NotBlank String roleCode, @NotNull Long expectedVersion) {}
    public record Status(@NotNull Boolean enabled, @NotNull Long expectedVersion) {}
    public record Reset(@NotNull Long expectedVersion) {}
}
