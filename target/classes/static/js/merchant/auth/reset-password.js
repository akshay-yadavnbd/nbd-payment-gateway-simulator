"use strict";

document.addEventListener("DOMContentLoaded", () => {
    const $ = id => document.getElementById(id);

    const form = $("resetPasswordForm");
    const messageBox = $("resetPasswordMessage");
    const submitButton = $("resetPasswordBtn");

    let passwordResetToken =
        new URLSearchParams(window.location.search).get("resetToken") || "";

    // Remove the token from the visible URL while retaining it in memory.
    if (passwordResetToken) {
        window.history.replaceState(
            {},
            document.title,
            window.location.pathname
        );
    } else {
        form.hidden = true;
        $("invalidTokenPanel").hidden = false;
        return;
    }

    function showMessage(text, success = true) {
        messageBox.textContent = text;
        messageBox.classList.toggle("error", !success);
        messageBox.hidden = false;
    }

    function setBusy(busy) {
        submitButton.disabled = busy;

        const label = submitButton.querySelector(".button-label");

        if (label) {
            label.textContent = busy
                ? "Please wait..."
                : "Reset password";
        }
    }

    function setupPasswordToggle(buttonId, inputId) {
        $(buttonId).addEventListener("click", () => {
            const input = $(inputId);
            const button = $(buttonId);
            const isHidden = input.type === "password";

            input.type = isHidden ? "text" : "password";
            button.textContent = isHidden ? "Hide" : "Show";
            button.setAttribute(
                "aria-label",
                isHidden ? "Hide password" : "Show password"
            );
        });
    }

    setupPasswordToggle("toggleNewPassword", "newPassword");
    setupPasswordToggle("toggleConfirmPassword", "confirmPassword");

    form.addEventListener("submit", async event => {
        event.preventDefault();

        messageBox.hidden = true;

        const newPassword = $("newPassword").value;
        const confirmPassword = $("confirmPassword").value;

        if (newPassword.length < 8 || newPassword.length > 72) {
            showMessage(
                "Password must be between 8 and 72 characters.",
                false
            );
            return;
        }

        if (newPassword !== confirmPassword) {
            showMessage("Passwords do not match.", false);
            return;
        }

        setBusy(true);

        try {
            const csrf = await getCsrfToken("merchants");

            const result = await api(
                "/api/v1/auth/merchant/reset-password",
                {
                    method: "POST",
                    headers: csrf,
                    body: JSON.stringify({
                        token: passwordResetToken,
                        newPassword: newPassword
                    })
                }
            );

            passwordResetToken = "";
            form.hidden = true;
            $("resetSuccess").hidden = false;

            if (result.message) {
                $("resetSuccess").querySelector("p").textContent =
                    result.message +
                    " You can now log in using your new password.";
            }
        } catch (error) {
            showMessage(
                error.message || "Unable to reset your password.",
                false
            );
        } finally {
            setBusy(false);
        }
    });
});