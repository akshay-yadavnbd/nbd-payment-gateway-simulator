"use strict";

document.addEventListener("DOMContentLoaded", () => {
    const $ = id => document.getElementById(id);

    const loginForm = $("loginForm");
    const loginButton = $("loginBtn");
    const loginMessage = $("loginMessage");

    function setBusy(button, busy, label) {
        button.disabled = busy;

        if (label) {
            button.querySelector(".button-label").textContent =
                busy ? "Signing in..." : label;
        }
    }

    function showMessage(element, text, success = true) {
        element.textContent = text;
        element.classList.toggle("error", !success);
        element.hidden = false;
    }

    function clearMessage(element) {
        element.textContent = "";
        element.hidden = true;
        element.classList.remove("error");
    }

    // Handle expired sessions.
    const params = new URLSearchParams(window.location.search);

    if (params.get("sessionExpired") === "true") {
        showMessage(
            loginMessage,
            "Your session has expired. Please sign in again.",
            false
        );

        window.history.replaceState(
            {},
            document.title,
            window.location.pathname
        );
    }

    // Show / hide password.
    $("togglePassword").addEventListener("click", () => {
        const password = $("loginPassword");
        const button = $("togglePassword");

        const isHidden = password.type === "password";

        password.type = isHidden ? "text" : "password";
        button.textContent = isHidden ? "Hide" : "Show";

        button.setAttribute(
            "aria-label",
            isHidden ? "Hide password" : "Show password"
        );
    });

    // Merchant login.
    loginForm.addEventListener("submit", async event => {
        event.preventDefault();
        clearMessage(loginMessage);

        const email = $("loginEmail").value.trim().toLowerCase();
        const password = $("loginPassword").value;

        if (!email || !password) {
            showMessage(
                loginMessage,
                "Please enter your business email and password.",
                false
            );
            return;
        }

        setBusy(loginButton, true, "Sign in");

        try {
            const result = await api(
                "/api/v1/merchants/login",
                {
                    method: "POST",
                    body: JSON.stringify({
                        email,
                        password
                    })
                }
            );

            loginForm.reset();

            window.location.replace("/merchant/dashboard.html");

            console.info("Merchant login successful.", {
                merchantId: result.merchantId || null
            });

        } catch (error) {
            showMessage(
                loginMessage,
                error.message || "Unable to sign in. Please try again.",
                false
            );
        } finally {
            setBusy(loginButton, false, "Sign in");
        }
    });

    // Forgot password panel.
    $("forgotPasswordBtn").addEventListener("click", () => {
        $("forgotPasswordPanel").hidden = false;

        $("forgotEmail").value =
            $("loginEmail").value.trim();

        clearMessage($("forgotPasswordMessage"));

        $("forgotEmail").focus();
    });

    $("backToLoginBtn").addEventListener("click", () => {
        $("forgotPasswordPanel").hidden = true;
        clearMessage($("forgotPasswordMessage"));
    });

    // Send password reset email.
    $("forgotPasswordForm").addEventListener(
        "submit",
        async event => {
            event.preventDefault();

            const button = $("sendResetBtn");
            const message = $("forgotPasswordMessage");
            const email = $("forgotEmail").value.trim().toLowerCase();

            clearMessage(message);
            button.disabled = true;
            button.textContent = "Sending...";

            try {
                const csrf = await getCsrfToken("merchants");

                const result = await api(
                    "/api/v1/auth/merchant/forgot-password",
                    {
                        method: "POST",
                        headers: csrf,
                        body: JSON.stringify({ email })
                    }
                );

                showMessage(
                    message,
                    result.message ||
                    "If your account is registered, you will receive a password reset link shortly."
                );

            } catch (error) {
                showMessage(
                    message,
                    error.message || "Unable to process your request.",
                    false
                );
            } finally {
                button.disabled = false;
                button.textContent = "Send reset link";
            }
        }
    );
});