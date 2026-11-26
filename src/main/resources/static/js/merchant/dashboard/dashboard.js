"use strict";

let merchantApiKey = "";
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

    const filtered = items.filter(payment => {
        const paymentId = String(payment.paymentId || "").toLowerCase();
        const matchesSearch = paymentId.includes(search);
        const matchesStatus = statusFilter === "ALL" ||
            String(payment.status || "").toUpperCase() === statusFilter;

        return matchesSearch && matchesStatus;
    });

    if (filtered.length === 0) {
        body.innerHTML = `
            <tr>
                <td colspan="6" class="table-empty">
                    ${items.length === 0
                        ? "No transactions yet. Your payment activity will appear here."
                        : "No transactions match your search."}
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

        const action = status === "SUCCESS"
            ? `<button class="refund-button"
                       type="button"
                       data-refund-id="${escapeHtml(payment.paymentId)}">
                   Full refund
               </button>`
            : "—";

        return `
            <tr>
                <td><span class="payment-id">${paymentId}</span></td>
                <td>${escapeHtml(amount)}</td>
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

async function generateApiKey() {
    const button = $("generateKeyBtn");
    const input = $("apiKeyInput");

    // Prevent another generation attempt if a key is already present.
    if (input.value.trim()) {
        showInlineMessage(
            "keyMessage",
            "An API key is already available. Use your existing key."
        );
        return;
    }

    const confirmed = window.confirm(
        "Generate your merchant API key? " +
        "Make sure to copy and store it securely."
    );

    if (!confirmed) return;

    setButtonLoading(button, true, "Generating key…");
    showInlineMessage("keyMessage", "");

    try {
        const csrfHeaders = await getCsrfToken("merchants");

        const result = await api("/api/v1/merchants/api-key", {
            method: "POST",
            headers: csrfHeaders
        });

        if (!result.apiKey) {
            throw new Error(
                result.message || "The server did not return an API key."
            );
        }

        merchantApiKey = result.apiKey;
        input.value = result.apiKey;
        input.type = "password";

        $("showKeyBtn").textContent = "Show";

        // Prevent another generation attempt in this page session.
        button.disabled = true;
        button.textContent = "API key generated";

        showInlineMessage(
            "keyMessage",
            "API key generated successfully. Copy and store it securely."
        );

    } catch (error) {
        showInlineMessage("keyMessage", error.message, true);
    } finally {
        setButtonLoading(button, false);

        if (input.value.trim()) {
            button.disabled = true;
            button.textContent = "API key generated";
        }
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
    $("generateKeyBtn").addEventListener("click", generateApiKey);
    $("paymentForm").addEventListener("submit", createPayment);

    $("transactionSearch").addEventListener("input", () => {
        renderTransactions(transactions);
    });

    $("statusFilter").addEventListener("change", () => {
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
}

document.addEventListener("DOMContentLoaded", initializeDashboard);