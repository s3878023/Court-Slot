const API_ROOT = "/api/v1";
const tokenStore = "courtslot.accessToken";
const accountStore = "courtslot.account";

function getToken() {
    return sessionStorage.getItem(tokenStore);
}

function getAccount() {
    try {
        return JSON.parse(sessionStorage.getItem(accountStore));
    } catch {
        return null;
    }
}

function saveAuth(response) {
    sessionStorage.setItem(tokenStore, response.accessToken);
    sessionStorage.setItem(accountStore, JSON.stringify({
        username: response.username,
        role: response.role
    }));
}

function clearAuth() {
    sessionStorage.removeItem(tokenStore);
    sessionStorage.removeItem(accountStore);
}

async function api(path, options = {}) {
    const headers = new Headers(options.headers || {});
    if (options.body !== undefined && !(options.body instanceof FormData)) {
        headers.set("Content-Type", "application/json");
    }
    if (getToken() && !path.startsWith("/auth/")) {
        headers.set("Authorization", `Bearer ${getToken()}`);
    }
    const response = await fetch(`${API_ROOT}${path}`, { ...options, headers });
    if (response.status === 401 && getToken()) {
        clearAuth();
        updateNavigation();
    }
    if (!response.ok) {
        let message = `Request failed (${response.status}).`;
        try {
            const body = await response.json();
            message = body.detail || body.message || message;
        } catch {
            // Use the status message if the server response is not JSON.
        }
        throw new Error(message);
    }
    if (response.status === 204) {
        return null;
    }
    return response.json();
}

function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, character => ({
        "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[character]);
}

function showNotice(message, type = "error") {
    const notice = document.querySelector("[data-notice]");
    if (!notice) {
        window.alert(message);
        return;
    }
    notice.className = `notice ${type}`;
    notice.textContent = message;
    notice.hidden = false;
}

function requireRole(role) {
    const account = getAccount();
    if (!getToken() || !account || (role && account.role !== role)) {
        window.location.assign("/login");
        return null;
    }
    return account;
}

function updateNavigation() {
    const nav = document.querySelector("[data-account-nav]");
    const account = getAccount();
    if (!nav) return;
    if (!account || !getToken()) {
        nav.innerHTML = '<a href="/login">Log in</a><a class="button small" href="/register">Join CourtSlot</a>';
        return;
    }
    const destination = account.role === "OWNER" ? "/owner" : "/my-bookings";
    nav.innerHTML = `<a href="${destination}">${account.role === "OWNER" ? "Owner dashboard" : "My bookings"}</a>
        <a href="/profile">Profile</a>
        <span>${escapeHtml(account.username)}</span>
        <button class="link-button" type="button" data-logout>Log out</button>`;
    nav.querySelector("[data-logout]").addEventListener("click", () => {
        clearAuth();
        window.location.assign("/");
    });
}

document.addEventListener("DOMContentLoaded", updateNavigation);
