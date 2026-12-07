"use strict";

let merchantApiKey = "";
let merchantApiKeys = [];
let newlyGeneratedApiKey = "";
let checkoutUrl = "";
let transactions = [];
let pendingIdempotencyKey = null;
let pendingPaymentAmount = null;

const $ = (id) => document.getElementById(id);

function showDashboardMessage(message, type = "success") {
    const element = $("dashboardMessage");
    element.textContent = message;
    element.className = `dashboard-message ${type}`;
}

function showInlineMessage(id, message, isError = false) {
    const element = $(id);
    element.textContent = message;
    element.className = `inline-message${isError ? " error" : ""}`;
}

function setButtonLoading(button, loading, loadingText = "Please wait…") {
    if (loading) {
        button.dataset.originalText = button.innerHTML;
        button.disabled = true;
        button.textContent = loadingText;
    } else {
        button.disabled = false;
        if (button.dataset.originalText) {
            button.innerHTML = button.dataset.originalText;
            delete button.dataset.originalText;
        }
    }
}

function redirectToLogin(sessionExpired = false) {
    const destination = sessionExpired
        ? "/merchant/login.html?sessionExpired=true"
        : "/merchant/login.html";

    window.location.replace(destination);
}

function formatDate(value) {
    if (!value) return "—";

    const date = new Date(value);

    if (Number.isNaN(date.getTime())) return "—";

    return date.toLocaleString("en-IN", {
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit"
    });
}

function formatCount(value) {
    return Number(value || 0).toLocaleString("en-IN");
}

function toPaise(value) {
    const normalized = String(value).trim();

    if (!/^\d+(\.\d{1,2})?$/.test(normalized)) {
        throw new Error("Enter a valid amount with up to two decimal places.");
    }

    const [rupees, fraction = ""] = normalized.split(".");
    return Number(BigInt(rupees) * 100n + BigInt((fraction + "00").slice(0, 2)));
}

function getStatusClass(status) {
    switch (String(status || "").toUpperCase()) {
        case "SUCCESS": return "status-success";
        case "FAILED": return "status-failed";
        case "PENDING": return "status-pending";
        case "REFUNDED": return "status-refunded";
        case "EXPIRED": return "status-expired";
        default: return "status-unknown";
    }
}

function getStatusCounts(items) {
    return items.reduce((counts, payment) => {
        const status = String(payment.status || "").toUpperCase();

        if (Object.prototype.hasOwnProperty.call(counts, status)) {
            counts[status]++;
        }

        return counts;
    }, {
        SUCCESS: 0,
        FAILED: 0,
        PENDING: 0,
        REFUNDED: 0,
        EXPIRED: 0
    });
}

function updateMetricCards(items) {
    const counts = getStatusCounts(items);
    const total = items.length;

    $("totalTransactions").textContent = formatCount(total);
    $("successfulTransactions").textContent = formatCount(counts.SUCCESS);
    $("failedTransactions").textContent = formatCount(counts.FAILED);
    $("pendingTransactions").textContent = formatCount(counts.PENDING);
    $("expiredTransactions").textContent = formatCount(counts.EXPIRED);

    $("statusTotal").textContent = formatCount(total);

    $("successLegend").textContent = formatCount(counts.SUCCESS);
    $("failedLegend").textContent = formatCount(counts.FAILED);
    $("pendingLegend").textContent = formatCount(counts.PENDING);
    $("refundedLegend").textContent = formatCount(counts.REFUNDED);
    $("expiredLegend").textContent = formatCount(counts.EXPIRED);

    const segments = [
        ["successSegment", counts.SUCCESS],
        ["failedSegment", counts.FAILED],
        ["pendingSegment", counts.PENDING],
        ["refundedSegment", counts.REFUNDED],
        ["expiredSegment", counts.EXPIRED]
    ];

    segments.forEach(([id, count]) => {
        $(id).style.width = total > 0
            ? `${(count / total) * 100}%`
            : "0%";
    });
}

function renderTransactions(items) {
    const body = $("transactionsBody");

    const search = $("transactionSearch").value.trim().toLowerCase();
    const statusFilter = $("statusFilter").value;
    const methodFilter = $("paymentMethodFilter").value;

    const filtered = items.filter(payment => {

        const paymentId = String(payment.paymentId || "").toLowerCase();

        // Support either camelCase or snake_case API properties.
        const method = String(
            payment.paymentMethod || payment.payment_method || ""
        ).toUpperCase();

        const matchesSearch = paymentId.includes(search);

        const matchesStatus = statusFilter === "ALL" ||
            String(payment.status || "").toUpperCase() === statusFilter;

        const matchesMethod = methodFilter === "ALL" ||
            method === methodFilter;

        return matchesSearch && matchesStatus && matchesMethod;
    });

    if (filtered.length === 0) {
        body.innerHTML = `
            <tr>
                <td colspan="7" class="table-empty">
                    ${items.length === 0
                        ? "No transactions yet. Your payment activity will appear here."
                        : "No transactions match your filters."}
                </td>
            </tr>`;

        $("transactionCount").textContent = "0 records shown";
        return;
    }

    body.innerHTML = filtered.map(payment => {

        const status = String(payment.status || "UNKNOWN").toUpperCase();

        const paymentId = escapeHtml(payment.paymentId || "—");

        const amount = formatAmount(payment.amountPaise);

        const errorCode = escapeHtml(payment.errorCode || "—");

        const createdAt = escapeHtml(formatDate(payment.createdAt));

        const method = String(
            payment.paymentMethod || payment.payment_method || ""
        ).toUpperCase();

        let methodLabel = "Unknown";
        let methodClass = "method-unknown";

        if (method === "UPI") {
            methodLabel = "UPI";
            methodClass = "method-upi";
        } else if (method === "CARD" ||
                   method === "CREDIT_CARD" ||
                   method === "DEBIT_CARD") {
            methodLabel = "Card";
            methodClass = "method-card";
        }

        const action = status === "SUCCESS"
            ? `<button class="refund-button"
                       type="button"
                       data-refund-id="${escapeHtml(payment.paymentId)}">
                   Full refund
               </button>`
            : "—";

        return `
            <tr>
                <td>
                    <span class="payment-id">${paymentId}</span>
                </td>

                <td>${escapeHtml(amount)}</td>

                <td>
                    <span class="payment-method-badge ${methodClass}">
                        ${methodLabel}
                    </span>
                </td>

                <td>
                    <span class="status-badge ${getStatusClass(status)}">
                        ${escapeHtml(status)}
                    </span>
                </td>

                <td>${errorCode}</td>

                <td>${createdAt}</td>

                <td>${action}</td>
            </tr>`;
    }).join("");

    $("transactionCount").textContent =
        `Showing ${filtered.length} of ${items.length} transactions`;
}

async function loadMerchantData() {
    try {
        const [balance, transactionData] = await Promise.all([
            api("/api/v1/merchants/balance"),
            api("/api/v1/merchants/transactions")
        ]);

        if (!balance || !Array.isArray(transactionData)) {
            throw new Error("The server returned an unexpected dashboard response.");
        }

        $("balanceText").textContent = formatAmount(balance.balancePaise);
        $("merchantId").textContent = balance.merchantId || "Merchant account";

        transactions = transactionData;

        updateMetricCards(transactions);
        renderTransactions(transactions);

        $("merchantName").textContent = "Merchant account";
        showDashboardMessage("Dashboard data updated successfully.", "success");

    } catch (error) {
        if (
            error.status === 401 ||
            /401|unauthorized|full authentication/i.test(error.message)
        ) {
            redirectToLogin(true);
            return;
        }

        showDashboardMessage(
            error.message || "Unable to load merchant dashboard data.",
            "error"
        );
    }
}

function getApiKeyStatus(key) {
    if (key.revokedAt) return "REVOKED";

    if (key.expiresAt && new Date(key.expiresAt).getTime() <= Date.now()) {
        return "EXPIRED";
    }

    return key.active ? "ACTIVE" : "INACTIVE";
}

function renderApiKeys(keys) {
    const body = $("apiKeysBody");

    if (!Array.isArray(keys) || keys.length === 0) {
        body.innerHTML = `
            <tr>
                <td colspan="6" class="table-empty">
                    No API keys found. Create an API key to get started.
                </td>
            </tr>`;
        return;
    }

    body.innerHTML = keys.map(key => {
        const status = getApiKeyStatus(key);
        const canRevoke = status === "ACTIVE";

        const prefix = escapeHtml(key.keyPrefix || "Key");
        const created = escapeHtml(formatDate(key.createdAt));
        const expires = escapeHtml(formatDate(key.expiresAt));
        const lastUsed = escapeHtml(formatDate(key.lastUsedAt));

        return `
            <tr>
                <td><span class="payment-id">${prefix}••••••</span></td>
                <td>${created}</td>
                <td>${expires}</td>
                <td>${lastUsed}</td>
                <td>
                    <span class="api-key-status status-${status.toLowerCase()}">
                        ${status}
                    </span>
                </td>
                <td>
                    ${canRevoke
                        ? `<button type="button"
                                   class="refund-button api-revoke-button"
                                   data-revoke-key-id="${Number(key.id)}">
                               Revoke
                           </button>`
                        : "—"}
                </td>
            </tr>`;
    }).join("");
}

async function loadApiKeys() {
    const body = $("apiKeysBody");

    try {
        const keys = await api("/api/v1/merchants/api-keys");

        if (!Array.isArray(keys)) {
            throw new Error("The server returned an invalid API key list.");
        }

        merchantApiKeys = keys;
        renderApiKeys(merchantApiKeys);

    } catch (error) {
        if (
            error.status === 401 ||
            /401|unauthorized|full authentication/i.test(error.message)
        ) {
            redirectToLogin(true);
            return;
        }

        body.innerHTML = `
            <tr>
                <td colspan="6" class="table-empty">
                    ${escapeHtml(error.message || "Unable to load API keys.")}
                </td>
            </tr>`;
    }
}

function displayNewApiKey(apiKey, message) {
    newlyGeneratedApiKey = apiKey;

    const panel = $("newApiKeyPanel");
    const input = $("newApiKeyValue");

    input.value = apiKey;
    input.type = "password";
    $("showNewKeyBtn").textContent = "Show";

    panel.hidden = false;

    showInlineMessage("keyMessage", message);
    panel.scrollIntoView({ behavior: "smooth", block: "nearest" });
}

async function createApiKey() {
    const button = $("generateKeyBtn");

    if (!window.confirm(
        "Create a new API key? The complete secret will be displayed only once."
    )) {
        return;
    }

    setButtonLoading(button, true, "Creating key…");
    showInlineMessage("keyMessage", "");

    try {
        const csrfHeaders = await getCsrfToken("merchants");

        const result = await api("/api/v1/merchants/api-key", {
            method: "POST",
            headers: csrfHeaders
        });

        if (!result || !result.apiKey) {
            throw new Error(result?.message || "The server did not return an API key.");
        }

        displayNewApiKey(
            result.apiKey,
            "API key created. Copy and store the secret securely now."
        );

        await loadApiKeys();

    } catch (error) {
        showInlineMessage("keyMessage", error.message, true);
    } finally {
        setButtonLoading(button, false);
    }
}

async function rotateApiKeys() {
    const button = $("rotateKeyBtn");

    if (!window.confirm(
        "Rotate your API keys? Existing active keys will remain valid " +
        "during the backend's 24-hour grace period."
    )) {
        return;
    }

    setButtonLoading(button, true, "Rotating keys…");
    showInlineMessage("keyMessage", "");

    try {
        const csrfHeaders = await getCsrfToken("merchants");

        const result = await api("/api/v1/merchants/api-key/rotate", {
            method: "POST",
            headers: csrfHeaders
        });

        if (!result || !result.apiKey) {
            throw new Error(result?.message || "The server did not return the rotated API key.");
        }

        displayNewApiKey(
            result.apiKey,
            "API keys rotated. Your previous active keys have a 24-hour grace period."
        );

        await loadApiKeys();

    } catch (error) {
        showInlineMessage("keyMessage", error.message, true);
    } finally {
        setButtonLoading(button, false);
    }
}

async function revokeApiKey(keyId) {
    const key = merchantApiKeys.find(item => Number(item.id) === Number(keyId));

    if (!key) {
        showInlineMessage("keyMessage", "API key was not found. Refresh the list.", true);
        return;
    }

    if (!window.confirm(
        `Revoke API key ${key.keyPrefix || key.id}? This takes effect immediately.`
    )) {
        return;
    }

    const button = document.querySelector(
        `[data-revoke-key-id="${Number(keyId)}"]`
    );

    if (button) setButtonLoading(button, true, "Revoking…");

    try {
        const csrfHeaders = await getCsrfToken("merchants");

        await api(
            `/api/v1/merchants/api-keys/${encodeURIComponent(keyId)}`,
            {
                method: "DELETE",
                headers: csrfHeaders
            }
        );

        // Clear the payment form key if it is the key being revoked.
        const paymentKey = $("apiKeyInput").value.trim();

        if (paymentKey && key.keyPrefix &&
            paymentKey.startsWith(key.keyPrefix)) {
            $("apiKeyInput").value = "";
            merchantApiKey = "";
        }

        showInlineMessage("keyMessage", "API key revoked successfully.");
        await loadApiKeys();

    } catch (error) {
        showInlineMessage("keyMessage", error.message, true);
        if (button) setButtonLoading(button, false);
    }
}

async function copyText(value, messageId, successMessage) {
    if (!value) {
        showInlineMessage(messageId, "Nothing to copy.", true);
        return;
    }

    try {
        await navigator.clipboard.writeText(value);
        showInlineMessage(messageId, successMessage);
    } catch {
        showInlineMessage(
            messageId,
            "Clipboard access was blocked. Please select and copy the value manually.",
            true
        );
    }
}

async function createPayment(event) {
    event.preventDefault();

    const button = $("createPaymentBtn");
    const amountValue = $("paymentAmount").value;

    let amountPaise;

    try {
        amountPaise = toPaise(amountValue);

        if (amountPaise < 100) {
            throw new Error("The minimum payment amount is ₹1.00.");
        }
    } catch (error) {
        showInlineMessage("paymentMessage", error.message, true);
        return;
    }

    const apiKey = $("apiKeyInput").value.trim();
    merchantApiKey = apiKey;

    if (!apiKey) {
        showInlineMessage(
            "paymentMessage",
            "Paste your existing API key or generate one before creating a payment request.",
            true
        );
        return;
    }

    const paymentMethods = [];

    if ($("enableCard").checked) paymentMethods.push("CARD");
    if ($("enableUpi").checked) paymentMethods.push("UPI");

    if (paymentMethods.length === 0) {
        showInlineMessage(
            "paymentMessage",
            "Select at least one payment method.",
            true
        );
        return;
    }

    if (
        !pendingIdempotencyKey ||
        pendingPaymentAmount !== amountPaise
    ) {
        pendingIdempotencyKey = crypto.randomUUID();
        pendingPaymentAmount = amountPaise;
    }

    setButtonLoading(button, true, "Creating payment link…");
    showInlineMessage("paymentMessage", "");
    $("checkoutSection").hidden = true;

    try {
        const result = await api("/api/v1/payments", {
            method: "POST",
            headers: {
                "X-API-Key": apiKey,
                "Idempotency-Key": pendingIdempotencyKey
            },
            body: JSON.stringify({
                amountPaise,
                currency: "INR",
                paymentMethods
            })
        });

        if (
            typeof result.checkoutToken !== "string" ||
            !/^[0-9a-f]{64}$/i.test(result.checkoutToken)
        ) {
            throw new Error("The server returned an invalid checkout token.");
        }

        const url = new URL("/payment.html", window.location.origin);
        url.searchParams.set("token", result.checkoutToken);

        checkoutUrl = url.toString();

        $("checkoutLink").value = checkoutUrl;
        $("checkoutSection").hidden = false;

        showInlineMessage(
            "paymentMessage",
            `Payment link created successfully. Payment ID: ${result.paymentId || "Created"}`
        );

        pendingIdempotencyKey = null;
        pendingPaymentAmount = null;

        $("paymentAmount").value = "";
        $("enableCard").checked = true;
        $("enableUpi").checked = true;

        await loadMerchantData();

    } catch (error) {
        showInlineMessage("paymentMessage", error.message, true);
        // Keep the same idempotency key when retrying an unsuccessful request.
    } finally {
        setButtonLoading(button, false);
    }
}

async function refundPayment(paymentId) {
    const confirmed = window.confirm(
        "Refund this payment in full? This action cannot be undone."
    );

    if (!confirmed) return;

    try {
        const csrfHeaders = await getCsrfToken("merchants");

        await api(
            `/api/v1/merchants/refunds/${encodeURIComponent(paymentId)}`,
            {
                method: "POST",
                headers: csrfHeaders
            }
        );

        showDashboardMessage("Full refund completed successfully.", "success");
        await loadMerchantData();

    } catch (error) {
        showDashboardMessage(
            error.message || "Unable to process the refund.",
            "error"
        );
    }
}

async function logout() {
    const confirmed = window.confirm("Are you sure you want to sign out?");
    if (!confirmed) return;

    const button = $("logoutBtn");
    button.disabled = true;

    try {
        const csrfHeaders = await getCsrfToken("merchants");

        await api("/logout", {
            method: "POST",
            headers: csrfHeaders
        });

        merchantApiKey = "";
        newlyGeneratedApiKey = "";
        merchantApiKeys = [];
        checkoutUrl = "";
        pendingIdempotencyKey = null;
        pendingPaymentAmount = null;

        redirectToLogin(false);

    } catch (error) {
        button.disabled = false;

        if (/401|unauthorized|full authentication/i.test(error.message)) {
            redirectToLogin(true);
            return;
        }

        showDashboardMessage(error.message || "Unable to sign out.", "error");
    }
}

function initializeDashboard() {
    $("currentDate").textContent = new Date().toLocaleDateString("en-IN", {
        weekday: "short",
        day: "2-digit",
        month: "short",
        year: "numeric"
    });

    $("footerYear").textContent = new Date().getFullYear();

    $("refreshBtn").addEventListener("click", loadMerchantData);
    $("logoutBtn").addEventListener("click", logout);
    $("generateKeyBtn").addEventListener("click", createApiKey);
    $("rotateKeyBtn").addEventListener("click", rotateApiKeys);
    $("refreshKeysBtn").addEventListener("click", loadApiKeys);

    $("apiKeysBody").addEventListener("click", event => {
        const button = event.target.closest("[data-revoke-key-id]");
        if (!button) return;

        revokeApiKey(button.dataset.revokeKeyId);
    });

    $("showNewKeyBtn").addEventListener("click", () => {
        const input = $("newApiKeyValue");
        const isHidden = input.type === "password";

        input.type = isHidden ? "text" : "password";
        $("showNewKeyBtn").textContent = isHidden ? "Hide" : "Show";
    });

    $("copyNewKeyBtn").addEventListener("click", () => {
        copyText(
            newlyGeneratedApiKey,
            "keyMessage",
            "New API key copied. Store it securely."
        );
    });

    $("useNewKeyBtn").addEventListener("click", () => {
        if (!newlyGeneratedApiKey) return;

        $("apiKeyInput").value = newlyGeneratedApiKey;
        merchantApiKey = newlyGeneratedApiKey;

        showInlineMessage(
            "keyMessage",
            "New API key selected for payment requests."
        );

        $("apiKeyInput").scrollIntoView({
            behavior: "smooth",
            block: "center"
        });
    });
    $("paymentForm").addEventListener("submit", createPayment);

    $("transactionSearch").addEventListener("input", () => {
        renderTransactions(transactions);
    });

    $("statusFilter").addEventListener("change", () => {
        renderTransactions(transactions);
    });

    $("paymentMethodFilter").addEventListener("change", () => {
        renderTransactions(transactions);
    });

    $("transactionsBody").addEventListener("click", event => {
        const button = event.target.closest("[data-refund-id]");
        if (!button) return;

        refundPayment(button.dataset.refundId);
    });

    $("copyKeyBtn").addEventListener("click", () => {
        const apiKey = $("apiKeyInput").value.trim();

        copyText(
            apiKey,
            "keyMessage",
            "API key copied. Keep it secure."
        );
    });

    $("showKeyBtn").addEventListener("click", () => {
        const input = $("apiKeyInput");
        const isHidden = input.type === "password";

        input.type = isHidden ? "text" : "password";

        $("showKeyBtn").textContent = isHidden ? "Hide" : "Show";

        $("showKeyBtn").setAttribute(
            "aria-label",
            isHidden ? "Hide API key" : "Show API key"
        );
    });

    $("apiKeyInput").addEventListener("input", () => {
        merchantApiKey = $("apiKeyInput").value.trim();
        showInlineMessage("keyMessage", "");
    });

    $("copyLinkBtn").addEventListener("click", () => {
        copyText(
            checkoutUrl,
            "paymentMessage",
            "Checkout link copied."
        );
    });

    $("openLinkBtn").addEventListener("click", () => {
        if (!checkoutUrl) return;

        window.open(
            checkoutUrl,
            "_blank",
            "noopener,noreferrer"
        );
    });

    $("mobileMenuBtn").addEventListener("click", () => {
        $("sidebar").classList.toggle("open");
    });

    document.querySelectorAll(".side-nav .nav-item").forEach(link => {
        link.addEventListener("click", () => {
            document.querySelectorAll(".side-nav .nav-item")
                .forEach(item => item.classList.remove("active"));

            link.classList.add("active");
            $("sidebar").classList.remove("open");
        });
    });

    loadMerchantData();
    loadApiKeys();
}

document.addEventListener("DOMContentLoaded", initializeDashboard);