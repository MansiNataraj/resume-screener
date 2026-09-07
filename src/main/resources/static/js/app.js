// Shared helpers used by every Thymeleaf page. The app is a stateless JWT
// API behind these pages: the token lives in localStorage and is attached
// to every fetch call, never in a server-side session.

function getToken() {
    return localStorage.getItem('jwt');
}

function saveSession(token, email, fullName, role) {
    localStorage.setItem('jwt', token);
    localStorage.setItem('email', email);
    localStorage.setItem('fullName', fullName);
    localStorage.setItem('role', role);
}

function clearSession() {
    localStorage.removeItem('jwt');
    localStorage.removeItem('email');
    localStorage.removeItem('fullName');
    localStorage.removeItem('role');
}

function requireAuth() {
    if (!getToken()) {
        window.location.href = '/login';
    }
}

async function api(path, options) {
    options = options || {};
    options.headers = options.headers || {};
    const token = getToken();
    if (token) {
        options.headers['Authorization'] = 'Bearer ' + token;
    }
    const response = await fetch(path, options);
    if (response.status === 401) {
        clearSession();
        window.location.href = '/login';
        throw new Error('Not authenticated');
    }
    const isJson = (response.headers.get('content-type') || '').includes('application/json');
    const body = isJson ? await response.json() : null;
    if (!response.ok) {
        const message = body && body.message ? body.message : ('Request failed (' + response.status + ')');
        const err = new Error(message);
        err.body = body;
        throw err;
    }
    return body;
}

function apiJson(path, method, data) {
    return api(path, {
        method: method,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(data)
    });
}

/**
 * Fetches a file from an authenticated (JWT-protected) endpoint and
 * returns it as a Blob.
 *
 * A plain <a href="..."> link can't be used for this: clicking it is a
 * normal browser navigation, which never attaches the Authorization
 * header the token lives behind - it always comes back 401. This instead
 * fetches the file with the token attached; downloadBlobFile() below
 * turns that into an actual file download.
 */
async function apiBlob(path) {
    const token = getToken();
    const headers = {};
    if (token) {
        headers['Authorization'] = 'Bearer ' + token;
    }
    const response = await fetch(path, { headers });
    if (response.status === 401) {
        clearSession();
        window.location.href = '/login';
        throw new Error('Not authenticated');
    }
    if (!response.ok) {
        let message = 'Download failed (' + response.status + ')';
        try {
            const errBody = await response.json();
            if (errBody && errBody.message) {
                message = errBody.message;
            }
        } catch (e) {
            // response wasn't JSON - keep the generic message
        }
        throw new Error(message);
    }
    return response.blob();
}

async function downloadBlobFile(path, filename) {
    const blob = await apiBlob(path);
    const blobUrl = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = blobUrl;
    link.download = filename || 'download.pdf';
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(blobUrl);
}

function renderNav() {
    const el = document.getElementById('nav-bar');
    if (!el) return;
    const loggedIn = !!getToken();
    el.innerHTML = loggedIn
        ? '<div><a href="/dashboard">Dashboard</a></div>' +
          '<div>' + (localStorage.getItem('fullName') || '') + ' (' + (localStorage.getItem('role') || '') + ') ' +
          '<a href="#" id="logout-link">Log out</a></div>'
        : '<div><a href="/login">Login</a> <a href="/register">Register</a></div>';
    const logout = document.getElementById('logout-link');
    if (logout) {
        logout.addEventListener('click', (e) => {
            e.preventDefault();
            clearSession();
            window.location.href = '/login';
        });
    }
}

document.addEventListener('DOMContentLoaded', renderNav);
