const paymentForm = document.getElementById("paymentForm");
const lookupForm = document.getElementById("lookupForm");
const lookupResult = document.getElementById("lookupResult");
const paymentsTableBody = document.getElementById("paymentsTableBody");
const totalPayments = document.getElementById("totalPayments");
const capturedValue = document.getElementById("capturedValue");
const refundedValue = document.getElementById("refundedValue");
const toast = document.getElementById("toast");
const paymentMethodInput = document.getElementById("paymentMethod");
const authShell = document.getElementById("authShell");
const pageShell = document.querySelector(".page-shell");
const loginForm = document.getElementById("loginForm");
const createAccountForm = document.getElementById("createAccountForm");
const forgotPasswordForm = document.getElementById("forgotPasswordForm");
const loginEmail = document.getElementById("loginEmail");
const loginPassword = document.getElementById("loginPassword");
const createAccountEmail = document.getElementById("createAccountEmail");
const createAccountPassword = document.getElementById("createAccountPassword");
const createAccountConfirmPassword = document.getElementById("createAccountConfirmPassword");
const forgotEmail = document.getElementById("forgotEmail");
const forgotNewPassword = document.getElementById("forgotNewPassword");
const forgotConfirmPassword = document.getElementById("forgotConfirmPassword");
const showCreateAccountButton = document.getElementById("showCreateAccount");
const showForgotPasswordButton = document.getElementById("showForgotPassword");
const backToLoginButton = document.getElementById("backToLogin");
const backToLoginFromCreateButton = document.getElementById("backToLoginFromCreate");
const logoutButton = document.getElementById("logoutButton");
const sessionEmail = document.getElementById("sessionEmail");
const paymentFlowHint = document.getElementById("paymentFlowHint");
const DEFAULT_REQUESTER_ACCOUNT_ID = "payment-side";
const DEFAULT_APPROVER_ACCOUNT_ID = "other-side";
const DEFAULT_LOGIN_EMAIL = "admin@payment.local";
const DEFAULT_LOGIN_PASSWORD = "admin123";
const DEFAULT_DEMO_MOBILE = "9876543210";
let paymentConfig = { hostedCheckoutEnabled: false, checkoutKeyId: null };
let razorpayScriptPromise;

document.addEventListener("DOMContentLoaded", async () => {
    bindEvents();
    seedAuthDefaults();
    seedFormDefaults();
    await restoreSession();
});

function bindEvents() {
    loginForm.addEventListener("submit", handleLogin);
    createAccountForm.addEventListener("submit", handleCreateAccount);
    forgotPasswordForm.addEventListener("submit", handleForgotPassword);
    showCreateAccountButton.addEventListener("click", showCreateAccount);
    showForgotPasswordButton.addEventListener("click", showForgotPassword);
    backToLoginButton.addEventListener("click", showLogin);
    backToLoginFromCreateButton.addEventListener("click", showLogin);
    logoutButton.addEventListener("click", handleLogout);
    paymentForm.addEventListener("submit", handleCreatePayment);
    lookupForm.addEventListener("submit", handleLookupPayment);
    paymentsTableBody.addEventListener("click", handleRefundClick);
    paymentMethodInput.addEventListener("change", handlePaymentMethodChange);
    handlePaymentMethodChange();
}

function seedAuthDefaults() {
    loginEmail.value = DEFAULT_LOGIN_EMAIL;
    loginPassword.value = DEFAULT_LOGIN_PASSWORD;
}

async function restoreSession() {
    try {
        const auth = await api("/api/auth/session", { suppressUnauthorizedRedirect: true });
        await renderAuthState(auth);
    } catch (error) {
        await renderAuthState({ authenticated: false, email: null });
    }
}

async function renderAuthState(auth) {
    const loggedIn = Boolean(auth?.authenticated);
    authShell.classList.toggle("hidden", loggedIn);
    pageShell.classList.toggle("hidden", !loggedIn);
    sessionEmail.textContent = auth?.email || DEFAULT_LOGIN_EMAIL;

    if (!loggedIn) {
        paymentConfig = { hostedCheckoutEnabled: false, checkoutKeyId: null };
        applyPaymentMode();
        showLogin();
        return;
    }

    await loadPaymentConfig();
    await loadPayments();
}

function showCreateAccount() {
    loginForm.classList.add("hidden");
    forgotPasswordForm.classList.add("hidden");
    createAccountForm.classList.remove("hidden");
    createAccountEmail.value = loginEmail.value.trim();
}

function showForgotPassword() {
    loginForm.classList.add("hidden");
    createAccountForm.classList.add("hidden");
    forgotPasswordForm.classList.remove("hidden");
    forgotEmail.value = loginEmail.value.trim() || DEFAULT_LOGIN_EMAIL;
}

function showLogin() {
    createAccountForm.classList.add("hidden");
    createAccountForm.reset();
    forgotPasswordForm.classList.add("hidden");
    forgotPasswordForm.reset();
    loginForm.classList.remove("hidden");
}

async function handleLogin(event) {
    event.preventDefault();

    try {
        const auth = await api("/api/auth/login", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                email: loginEmail.value.trim(),
                password: loginPassword.value
            }),
            suppressUnauthorizedRedirect: true
        });

        showToast(auth.message || "Login successful", "success");
        await renderAuthState(auth);
    } catch (error) {
        showToast(error.message, "error");
    }
}

async function handleCreateAccount(event) {
    event.preventDefault();
    const email = createAccountEmail.value.trim();
    const password = createAccountPassword.value;
    const confirmPassword = createAccountConfirmPassword.value;

    if (password.length < 6) {
        showToast("Password must be at least 6 characters", "error");
        return;
    }

    if (password !== confirmPassword) {
        showToast("Passwords do not match", "error");
        return;
    }

    try {
        const result = await api("/api/auth/register", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ email, password }),
            suppressUnauthorizedRedirect: true
        });

        loginEmail.value = email;
        loginPassword.value = "";
        showLogin();
        showToast(result.message, "success");
    } catch (error) {
        showToast(error.message, "error");
    }
}

async function handleForgotPassword(event) {
    event.preventDefault();
    const email = forgotEmail.value.trim();
    const newPassword = forgotNewPassword.value;
    const confirmPassword = forgotConfirmPassword.value;

    if (newPassword.length < 6) {
        showToast("Password must be at least 6 characters", "error");
        return;
    }

    if (newPassword !== confirmPassword) {
        showToast("Passwords do not match", "error");
        return;
    }

    try {
        const result = await api("/api/auth/forgot-password", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ email, newPassword }),
            suppressUnauthorizedRedirect: true
        });

        loginEmail.value = email;
        loginPassword.value = "";
        showLogin();
        showToast(result.message, "success");
    } catch (error) {
        showToast(error.message, "error");
    }
}

async function handleLogout() {
    try {
        await api("/api/auth/logout", {
            method: "POST",
            suppressUnauthorizedRedirect: true
        });
    } catch (error) {
        showToast(error.message, "error");
    } finally {
        await renderAuthState({ authenticated: false, email: null });
        showToast("Logged out", "success");
    }
}

async function handleCreatePayment(event) {
    event.preventDefault();
    const submitButton = paymentForm.querySelector("button[type='submit']");
    submitButton.disabled = true;

    const formData = new FormData(paymentForm);
    const payload = Object.fromEntries(formData.entries());
    payload.amount = Number(payload.amount).toFixed(2);
    payload.currency = payload.currency.toUpperCase();
    payload.paymentMethod = payload.paymentMethod.toUpperCase();

    try {
        const payment = await api("/api/payments", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload)
        });

        if (payment.checkoutEnabled) {
            renderLookupResult(payment);
            await openHostedCheckout(payment);
        } else if (payment.otpRequired) {
            const otp = window.prompt(
                `Enter OTP for payment ${payment.paymentId}. Demo OTP: ${payment.demoOtp}`,
                payment.demoOtp || ""
            );

            if (!otp) {
                renderLookupResult(payment);
                showToast(`OTP sent for ${payment.paymentId}`, "success");
                await loadPayments();
                return;
            }

            const verifiedPayment = await api(`/api/payments/${payment.paymentId}/otp/verify`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ otp })
            });

            renderLookupResult(verifiedPayment);
            showToast(
                `Payment ${verifiedPayment.status.toLowerCase()} for ${verifiedPayment.paymentId}`,
                verifiedPayment.status === "FAILED" ? "error" : "success"
            );
        } else if (payment.mpinRequired) {
            const mpin = window.prompt(
                `Enter MPIN for payment ${payment.paymentId}. Demo MPIN: ${payment.demoMpin}`,
                payment.demoMpin || ""
            );

            if (!mpin) {
                renderLookupResult(payment);
                showToast(`MPIN requested for ${payment.paymentId}`, "success");
                await loadPayments();
                return;
            }

            const verifiedPayment = await api(`/api/payments/${payment.paymentId}/mpin/verify`, {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ mpin })
            });

            renderLookupResult(verifiedPayment);
            showToast(
                `Payment ${verifiedPayment.status.toLowerCase()} for ${verifiedPayment.paymentId}`,
                verifiedPayment.status === "FAILED" ? "error" : "success"
            );
        } else {
            renderLookupResult(payment);
            showToast(
                `Payment ${payment.status.toLowerCase()} for ${payment.paymentId}`,
                payment.status === "FAILED" ? "error" : "success"
            );
        }

        paymentForm.reset();
        seedFormDefaults();
        await loadPayments();
    } catch (error) {
        showToast(error.message, "error");
    } finally {
        submitButton.disabled = false;
    }
}

async function handleLookupPayment(event) {
    event.preventDefault();
    const paymentId = document.getElementById("lookupPaymentId").value.trim();
    if (!paymentId) {
        showToast("Enter a payment ID to search.", "error");
        return;
    }

    try {
        const payment = await api(`/api/payments/${paymentId}`);
        renderLookupResult(payment);
        showToast(`Loaded payment ${payment.paymentId}`, "success");
    } catch (error) {
        lookupResult.className = "detail-card empty-state";
        lookupResult.textContent = error.message;
        showToast(error.message, "error");
    }
}

async function handleRefundClick(event) {
    const button = event.target.closest(".refund-button");
    if (!button) {
        return;
    }

    const paymentId = button.dataset.paymentId;
    const remaining = button.dataset.remaining;
    const refundAmount = window.prompt(
        `Enter refund amount. Remaining refundable amount: ${remaining}`,
        remaining
    );

    if (!refundAmount) {
        return;
    }

    button.disabled = true;

    try {
        const payment = await api(`/api/payments/${paymentId}/refund`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
                amount: Number(refundAmount).toFixed(2),
                requestedByAccountId: DEFAULT_REQUESTER_ACCOUNT_ID,
                approverAccountId: DEFAULT_APPROVER_ACCOUNT_ID
            })
        });

        renderLookupResult(payment);
        showToast(`Refund request sent for ${payment.paymentId}`, "success");
        await loadPayments();
    } catch (error) {
        showToast(error.message, "error");
    } finally {
        button.disabled = false;
    }
}

async function loadPayments() {
    try {
        const payments = await api("/api/payments");
        renderPayments(payments);
        renderMetrics(payments);
    } catch (error) {
        if (error.message !== "Login required") {
            showToast(error.message, "error");
        }
    }
}

async function loadPaymentConfig() {
    try {
        paymentConfig = await api("/api/payments/config");
    } catch (error) {
        paymentConfig = { hostedCheckoutEnabled: false, checkoutKeyId: null };
        throw error;
    } finally {
        applyPaymentMode();
    }
}

function applyPaymentMode() {
    const hosted = Boolean(paymentConfig.hostedCheckoutEnabled);
    paymentFlowHint.textContent = hosted
        ? "Razorpay checkout is active. Enter amount and method, then complete payment in the Razorpay popup."
        : "Card payments use demo OTP and UPI payments use demo MPIN. Cards ending in 0000 are declined by the mock processor.";
    handlePaymentMethodChange();
}

function renderPayments(payments) {
    if (!payments.length) {
        paymentsTableBody.innerHTML = "<tr><td colspan='7' class='table-empty'>No payments yet.</td></tr>";
        return;
    }

    paymentsTableBody.innerHTML = payments
        .slice()
        .reverse()
        .map((payment) => {
            const refundableAmount = Number(payment.amount) - Number(payment.refundedAmount);
            const canRefund = payment.refundEligible && refundableAmount > 0;
            const paymentSource = payment.paymentMethod === "UPI"
                ? (payment.maskedUpiId || "Razorpay Checkout")
                : (payment.maskedCardNumber || "Razorpay Checkout");
            const refundHint = payment.refundEligible
                ? `Refund until ${formatDate(payment.refundDeadline)}`
                : payment.status === "REFUND_PENDING_APPROVAL"
                    ? "Refund request sent, waiting for approval"
                    : "Refund window closed";

            return `
                <tr>
                    <td>${payment.paymentId}</td>
                    <td>${payment.merchantId}</td>
                    <td>${formatMoney(payment.currency, payment.amount)}</td>
                    <td><span class="status-badge status-${payment.status}">${payment.status.replaceAll("_", " ")}</span></td>
                    <td>${paymentSource}</td>
                    <td>${formatDate(payment.updatedAt)}</td>
                    <td>
                        ${canRefund
                            ? `<button class="refund-button" data-payment-id="${payment.paymentId}" data-remaining="${refundableAmount.toFixed(2)}">Request Refund</button>`
                            : `<span class="empty-state">${refundHint}</span>`}
                    </td>
                </tr>
            `;
        })
        .join("");
}

function renderMetrics(payments) {
    totalPayments.textContent = payments.length;

    const captured = payments.reduce((sum, payment) => sum + Number(payment.amount || 0), 0);
    const refunded = payments.reduce((sum, payment) => sum + Number(payment.refundedAmount || 0), 0);

    capturedValue.textContent = formatMoney("INR", captured.toFixed(2));
    refundedValue.textContent = formatMoney("INR", refunded.toFixed(2));
}

function renderLookupResult(payment) {
    const isOtpPending = payment.status === "OTP_PENDING";
    const isMpinPending = payment.status === "MPIN_PENDING";
    const isRefundPending = payment.status === "REFUND_PENDING_APPROVAL";
    const refundRequestMessage = isRefundPending
        ? "<div>Refund Request Status: Request sent, waiting for approval</div>"
        : "";
    const refundValueLabel = isRefundPending ? "Requested Refund" : "Refunded";
    const refundValue = isRefundPending
        ? formatMoney(payment.currency, payment.pendingRefundAmount || 0)
        : formatMoney(payment.currency, payment.refundedAmount);
    const pendingRefundLine = isRefundPending
        ? `<div>Pending Refund: ${formatMoney(payment.currency, payment.pendingRefundAmount || 0)}</div>`
        : "";
    const displayMessage = isRefundPending
        ? "Refund request sent, waiting for approval"
        : isOtpPending
            ? "OTP sent to card holder, waiting for verification"
            : isMpinPending
                ? "UPI MPIN requested, waiting for verification"
            : payment.message;
    const otpLines = isOtpPending
        ? `
        <div>OTP Status: Waiting for verification</div>
        <div>Demo OTP: ${payment.demoOtp || "Not available"}</div>
        <div>OTP Expires: ${formatDate(payment.otpExpiresAt)}</div>
        `
        : "";
    const mpinLines = isMpinPending
        ? `
        <div>MPIN Status: Waiting for verification</div>
        <div>Demo MPIN: ${payment.demoMpin || "Not available"}</div>
        <div>MPIN Expires: ${formatDate(payment.otpExpiresAt)}</div>
        `
        : "";

    lookupResult.className = "detail-card";
    lookupResult.innerHTML = `
        <strong>${payment.paymentId}</strong>
        <div>Status: <span class="status-badge status-${payment.status}">${payment.status.replaceAll("_", " ")}</span></div>
        <div>Merchant: ${payment.merchantId}</div>
        <div>Customer: ${payment.customerEmail}</div>
        <div>Amount: ${formatMoney(payment.currency, payment.amount)}</div>
        <div>${refundValueLabel}: ${refundValue}</div>
        <div>${payment.paymentMethod === "UPI" ? "UPI ID" : "Card"}: ${payment.paymentMethod === "UPI" ? (payment.maskedUpiId || "Razorpay Checkout") : (payment.maskedCardNumber || "Razorpay Checkout")}</div>
        <div>Processor Ref: ${payment.processorReference}</div>
        <div>Message: ${displayMessage}</div>
        ${otpLines}
        ${mpinLines}
        ${pendingRefundLine}
        ${refundRequestMessage}
        <div>Refund Deadline: ${formatDate(payment.refundDeadline)}</div>
        <div>Refund Available: ${payment.refundEligible ? "Yes" : "No"}</div>
        <div>Updated: ${formatDate(payment.updatedAt)}</div>
    `;
}

function seedFormDefaults() {
    paymentForm.merchantId.value = "merchant-demo";
    paymentForm.amount.value = "100.00";
    paymentForm.currency.value = "INR";
    paymentForm.paymentMethod.value = "CARD";
    paymentForm.cardNumber.value = "4111111111111111";
    paymentForm.upiId.value = "demo@upi";
    paymentForm.expiryMonth.value = "12";
    paymentForm.expiryYear.value = "2099";
    paymentForm.cvv.value = "123";
    handlePaymentMethodChange();
}

function handlePaymentMethodChange() {
    if (paymentConfig.hostedCheckoutEnabled) {
        document.querySelectorAll(".card-only-field, .upi-only-field").forEach((field) => {
            field.classList.add("hidden");
        });
        paymentForm.cardNumber.required = false;
        paymentForm.expiryMonth.required = false;
        paymentForm.expiryYear.required = false;
        paymentForm.cvv.required = false;
        paymentForm.upiId.required = false;
        return;
    }

    const isCard = paymentMethodInput.value === "CARD";
    document.querySelectorAll(".card-only-field").forEach((field) => {
        field.classList.toggle("hidden", !isCard);
    });
    document.querySelectorAll(".upi-only-field").forEach((field) => {
        field.classList.toggle("hidden", isCard);
    });

    paymentForm.cardNumber.required = isCard;
    paymentForm.expiryMonth.required = isCard;
    paymentForm.expiryYear.required = isCard;
    paymentForm.cvv.required = isCard;
    paymentForm.upiId.required = !isCard;
}

async function openHostedCheckout(payment) {
    await ensureRazorpayScript();

    if (!window.Razorpay) {
        throw new Error("Razorpay checkout script failed to load");
    }

    if (!payment.checkoutKeyId || !payment.checkoutOrderId) {
        throw new Error("Razorpay checkout details are missing from the payment response");
    }

    await new Promise((resolve, reject) => {
        const razorpay = new window.Razorpay({
            key: payment.checkoutKeyId,
            amount: Math.round(Number(payment.amount) * 100),
            currency: payment.currency,
            name: "Payment Gateway Demo",
            description: `Payment ${payment.paymentId}`,
            order_id: payment.checkoutOrderId,
            prefill: {
                email: payment.customerEmail,
                contact: DEFAULT_DEMO_MOBILE
            },
            notes: {
                appPaymentId: payment.paymentId,
                merchantId: payment.merchantId
            },
            handler: async (response) => {
                try {
                    const confirmedPayment = await api(`/api/payments/${payment.paymentId}/confirm`, {
                        method: "POST",
                        headers: { "Content-Type": "application/json" },
                        body: JSON.stringify({
                            razorpayOrderId: response.razorpay_order_id,
                            razorpayPaymentId: response.razorpay_payment_id,
                            razorpaySignature: response.razorpay_signature
                        })
                    });

                    renderLookupResult(confirmedPayment);
                    showToast(`Payment captured for ${confirmedPayment.paymentId}`, "success");
                    await loadPayments();
                    resolve();
                } catch (error) {
                    reject(error);
                }
            },
            modal: {
                ondismiss: () => {
                    renderLookupResult(payment);
                    reject(new Error("Payment popup was closed before completion"));
                }
            },
            theme: {
                color: "#2457d6"
            }
        });

        razorpay.open();
    });
}

function ensureRazorpayScript() {
    if (window.Razorpay) {
        return Promise.resolve();
    }

    if (razorpayScriptPromise) {
        return razorpayScriptPromise;
    }

    razorpayScriptPromise = new Promise((resolve, reject) => {
        const script = document.createElement("script");
        script.src = "https://checkout.razorpay.com/v1/checkout.js";
        script.async = true;
        script.onload = () => resolve();
        script.onerror = () => reject(new Error("Unable to load Razorpay checkout script"));
        document.head.appendChild(script);
    });

    return razorpayScriptPromise;
}

async function api(url, options = {}) {
    const { suppressUnauthorizedRedirect = false, ...fetchOptions } = options;
    const response = await fetch(url, fetchOptions);
    const contentType = response.headers.get("content-type") || "";
    const body = contentType.includes("application/json") ? await response.json() : await response.text();

    if (response.status === 401) {
        if (!suppressUnauthorizedRedirect) {
            renderAuthState({ authenticated: false, email: null });
        }
        throw new Error(body.message || "Login required");
    }

    if (!response.ok) {
        throw new Error(body.message || "Request failed");
    }

    return body;
}

function formatMoney(currency, amount) {
    return new Intl.NumberFormat("en-IN", {
        style: "currency",
        currency: currency || "INR",
        minimumFractionDigits: 2
    }).format(Number(amount || 0));
}

function formatDate(value) {
    if (!value) {
        return "N/A";
    }

    return new Intl.DateTimeFormat("en-IN", {
        dateStyle: "medium",
        timeStyle: "short"
    }).format(new Date(value));
}

let toastTimer;
function showToast(message, type) {
    toast.textContent = message;
    toast.className = `toast ${type}`;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
        toast.className = "toast hidden";
    }, 3200);
}
