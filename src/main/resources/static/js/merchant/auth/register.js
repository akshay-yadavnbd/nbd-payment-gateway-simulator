"use strict";

document.addEventListener("DOMContentLoaded", async () => {
    const $ = id => document.getElementById(id);

    const verificationStep = $("verificationStep");
    const registrationStep = $("registrationStep");
    const registrationSuccess = $("registrationSuccess");

    const registrationMessage = $("registrationMessage");

    let verifiedEmail = "";
    let lastVerificationEmail = "";

    function showMessage(text, success = true) {
        registrationMessage.textContent = text;
        registrationMessage.classList.toggle("error", !success);
        registrationMessage.hidden = false;
    }

    function clearMessage() {
        registrationMessage.textContent = "";
        registrationMessage.hidden = true;
        registrationMessage.classList.remove("error");
    }

    function setBusy(button, busy, label) {
        button.disabled = busy;

        const buttonLabel = button.querySelector(".button-label");

        if (buttonLabel && label) {
            buttonLabel.textContent = busy ? "Please wait..." : label;
        }
    }

    function showVerificationStep() {
        verificationStep.hidden = false;
        registrationStep.hidden = true;
        registrationSuccess.hidden = true;

        $("progressStep1").classList.add("active");
        $("progressStep1").classList.remove("complete");

        $("progressStep2").classList.remove("active", "complete");
        $("progressLine").classList.remove("complete");
    }

    function showRegistrationStep(email) {
        verifiedEmail = email;

        verificationStep.hidden = true;
        registrationStep.hidden = false;
        registrationSuccess.hidden = true;

        $("registerEmail").value = email;

        $("progressStep1").classList.remove("active");
        $("progressStep1").classList.add("complete");

        $("progressStep2").classList.add("active");
        $("progressLine").classList.add("complete");

        clearMessage();
        $("businessName").focus();
    }

    function showSuccess(result) {
        verificationStep.hidden = true;
        registrationStep.hidden = true;
        registrationSuccess.hidden = false;

        $("progressStep1").classList.remove("active");
        $("progressStep1").classList.add("complete");

        $("progressStep2").classList.remove("active");
        $("progressStep2").classList.add("complete");

        $("merchantIdResult").textContent =
            result.merchantId || "Created successfully";

        clearMessage();
    }

    function showVerificationSent(email, message) {
        $("verificationSentPanel").hidden = false;

        $("verificationSentText").textContent =
            message || `We've sent a verification link to ${email}.`;

        $("verificationEmail").value = email;
    }

    async function checkRegistrationAuthorization() {
        try {
            const result = await api(
                "/api/v1/email-verification/registration-status"
            );

            if (result.verified === true && result.email) {
                showRegistrationStep(result.email);
                return true;
            }

            showVerificationStep();
            return false;

        } catch (error) {
            showVerificationStep();

            showMessage(
                error.message || "Unable to check email verification status.",
                false
            );

            return false;
        }
    }

    // Handle return from the email verification link.
    const params = new URLSearchParams(window.location.search);
    const verificationStatus = params.get("verification");

    if (verificationStatus === "invalid") {
        showMessage(
            "This verification link is invalid, expired, or already used. Please request a new verification email.",
            false
        );
    }

    if (verificationStatus === "success") {
        showMessage(
            "Email verification completed. You can now finish your registration."
        );
    }

    // Remove query parameters after reading them.
    if (verificationStatus) {
        window.history.replaceState(
            {},
            document.title,
            window.location.pathname
        );
    }

    await checkRegistrationAuthorization();

    // Send verification email.
    $("verificationForm").addEventListener(
        "submit",
        async event => {
            event.preventDefault();
            clearMessage();

            const button = $("verifyEmailBtn");
            const email = $("verificationEmail")
                .value.trim().toLowerCase();

            if (!email) {
                showMessage("Please enter your business email.", false);
                return;
            }

            setBusy(button, true, "Send verification link");

            try {
                const csrf = await getCsrfToken("merchants");

                const result = await api(
                    "/api/v1/email-verification/send",
                    {
                        method: "POST",
                        headers: csrf,
                        body: JSON.stringify({ email })
                    }
                );

                lastVerificationEmail = email;

                showVerificationSent(
                    email,
                    result.message ||
                    `We've sent a verification link to ${email}.`
                );

                showMessage(
                    "Verification email requested successfully."
                );

            } catch (error) {
                showMessage(
                    error.message || "Unable to send verification email.",
                    false
                );
            } finally {
                setBusy(button, false, "Send verification link");
            }
        }
    );

    // Resend verification email.
    $("resendVerificationBtn").addEventListener(
        "click",
        async () => {
            const email = lastVerificationEmail ||
                $("verificationEmail").value.trim().toLowerCase();

            if (!email) {
                showMessage(
                    "Enter your business email before requesting verification.",
                    false
                );
                return;
            }

            const button = $("resendVerificationBtn");
            button.disabled = true;
            button.textContent = "Sending...";

            try {
                const csrf = await getCsrfToken("merchants");

                const result = await api(
                    "/api/v1/email-verification/send",
                    {
                        method: "POST",
                        headers: csrf,
                        body: JSON.stringify({ email })
                    }
                );

                lastVerificationEmail = email;

                showMessage(
                    result.message || "Verification email sent."
                );

            } catch (error) {
                showMessage(
                    error.message || "Unable to resend verification email.",
                    false
                );
            } finally {
                button.disabled = false;
                button.textContent = "Resend verification email";
            }
        }
    );

    // Show / hide registration password.
    $("toggleRegisterPassword").addEventListener("click", () => {
        const input = $("registerPassword");
        const button = $("toggleRegisterPassword");

        const isHidden = input.type === "password";

        input.type = isHidden ? "text" : "password";
        button.textContent = isHidden ? "Hide" : "Show";
    });

    $("changeRegistrationEmailBtn").addEventListener("click", async () => {
        const button = $("changeRegistrationEmailBtn");

        button.disabled = true;
        button.textContent = "Please wait...";

        try {
            const csrf = await getCsrfToken("merchants");

            await api(
                "/api/v1/email-verification/clear-authorization",
                {
                    method: "POST",
                    headers: csrf
                }
            );

            verifiedEmail = "";
            lastVerificationEmail = "";

            $("verificationEmail").value = "";
            $("verificationSentPanel").hidden = true;
            $("changeRegistrationEmailBtn").hidden = true;

            $("registerForm").reset();

            showVerificationStep();
            clearMessage();
            $("verificationEmail").focus();
        } catch (error) {
            showMessage(
                error.message || "Unable to restart email verification. Please try again.",
                false
            );
        } finally {
            button.disabled = false;
            button.textContent = "Use a different email";
        }
    });

    // Create merchant account.
    $("registerForm").addEventListener(
        "submit",
        async event => {
            event.preventDefault();
            clearMessage();

            const button = $("registerBtn");

            const businessName = $("businessName")
                .value.trim();

            const password = $("registerPassword").value;

            if (!verifiedEmail) {
                showMessage(
                    "Your email verification is missing. Please verify your email again.",
                    false
                );
                showVerificationStep();
                return;
            }

            if (!businessName) {
                showMessage("Please enter your business name.", false);
                return;
            }

            if (password.length < 8 || password.length > 72) {
                showMessage(
                    "Password must be between 8 and 72 characters.",
                    false
                );
                return;
            }

            setBusy(button, true, "Create merchant account");

            try {
                const result = await api(
                    "/api/v1/merchants",
                    {
                        method: "POST",
                        body: JSON.stringify({
                            businessName,
                            email: verifiedEmail,
                            password
                        })
                    }
                );

                showSuccess(result);
                $("registerForm").reset();

                verifiedEmail = "";

            } catch (error) {
                const errorMessage = error.message || "Merchant registration failed.";

                const isDuplicateEmail =
                    /already\s+(registered|exists|exist)|email.*(registered|exists|exist)|duplicate/i
                        .test(errorMessage);

                if (isDuplicateEmail) {
                    showMessage(
                        "This email address is already registered. Please use a different email address to create a new merchant account.",
                        false
                    );

                    $("changeRegistrationEmailBtn").hidden = false;
                } else {
                    showMessage(errorMessage, false);
                }

                if (
                    !isDuplicateEmail &&
                    /verification|authorization|expired|verified/i.test(errorMessage)
                ) {
                    const authorized = await checkRegistrationAuthorization();

                    if (!authorized) {
                        showMessage(
                            "Your email verification may have expired. Please verify your email again.",
                            false
                        );
                    }
                }
            } finally {
                setBusy(button, false, "Create merchant account");
            }
        }
    );
});