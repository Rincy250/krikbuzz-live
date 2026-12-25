// Small helper for the backend. Keeps the login token and turns errors into plain messages.
const TOKEN_KEY = 'krikbuzz.token';
const USER_KEY = 'krikbuzz.user';

function read(key) {
  try { return localStorage.getItem(key); } catch { return null; }
}
function write(key, value) {
  try { value == null ? localStorage.removeItem(key) : localStorage.setItem(key, value); } catch { /* private mode */ }
}

export function savedSession() {
  const token = read(TOKEN_KEY);
  const user = read(USER_KEY);
  try { return token && user ? { token, user: JSON.parse(user) } : null; } catch { return null; }
}

export function saveSession(session) {
  write(TOKEN_KEY, session?.token ?? null);
  write(USER_KEY, session ? JSON.stringify(session.user) : null);
}

export class ApiError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

export async function api(path, { method = 'GET', body, token } = {}) {
  let res;
  try {
    res = await fetch(path, {
      method,
      headers: {
        ...(body !== undefined && { 'Content-Type': 'application/json' }),
        ...(token && { Authorization: `Bearer ${token}` }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'No connection. Check your network and try again.');
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(res.status, data.error || `Something went wrong (${res.status})`);
  return data;
}

/** "0.3" means the third ball of the first over, the way cricket writes it. */
export function overText(ball) {
  return `${ball.over - 1}.${ball.legal ? ball.ballInOver : ball.ballInOver + 1}`;
}
