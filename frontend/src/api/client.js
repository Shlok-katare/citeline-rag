const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');
const TOKEN_STORAGE_KEY = 'enterprise_rag_token';
const REFRESH_TOKEN_STORAGE_KEY = 'enterprise_rag_refresh_token';

export class ApiError extends Error {
  constructor(message, status, validationErrors = null) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.validationErrors = validationErrors;
  }
}

export function getStoredToken() {
  return localStorage.getItem(TOKEN_STORAGE_KEY);
}

export function setStoredToken(token) {
  if (token) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
  }
}

export function getStoredRefreshToken() {
  return localStorage.getItem(REFRESH_TOKEN_STORAGE_KEY);
}

export function setStoredRefreshToken(token) {
  if (token) {
    localStorage.setItem(REFRESH_TOKEN_STORAGE_KEY, token);
  } else {
    localStorage.removeItem(REFRESH_TOKEN_STORAGE_KEY);
  }
}

let onUnauthorizedHandler = null;
let inflightRefreshPromise = null;

export function registerUnauthorizedHandler(handler) {
  onUnauthorizedHandler = handler;
}

async function tryRefreshAccessToken() {
  const refreshToken = getStoredRefreshToken();
  if (!refreshToken) {
    return null;
  }
  if (!inflightRefreshPromise) {
    inflightRefreshPromise = fetch(`${API_BASE_URL}/api/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken }),
    })
      .then(async (res) => {
        if (!res.ok) return null;
        const data = await res.json().catch(() => null);
        if (!data?.accessToken) return null;
        setStoredToken(data.accessToken);
        if (data.refreshToken) {
          setStoredRefreshToken(data.refreshToken);
        }
        return data.accessToken;
      })
      .catch(() => null)
      .finally(() => {
        inflightRefreshPromise = null;
      });
  }
  return inflightRefreshPromise;
}

async function request(path, options = {}, hasRetried = false) {
  const token = getStoredToken();
  const headers = new Headers(options.headers || {});

  if (!headers.has('Content-Type') && options.body && !(options.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json');
  }
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers,
  });

  if (response.status === 204) {
    return null;
  }

  const isAuthEndpoint =
    path.startsWith('/api/auth/login') ||
    path.startsWith('/api/auth/register') ||
    path.startsWith('/api/auth/refresh');

  if (response.status === 401 && !hasRetried && !isAuthEndpoint) {
    const newToken = await tryRefreshAccessToken();
    if (newToken) {
      return request(path, options, true);
    }
  }

  const contentType = response.headers.get('content-type') || '';
  const payload = contentType.includes('application/json')
    ? await response.json().catch(() => null)
    : await response.text().catch(() => null);

  if (!response.ok) {
    if (response.status === 401 && onUnauthorizedHandler) {
      onUnauthorizedHandler();
    }
    const isProxyDown =
      response.status === 502 ||
      response.status === 503 ||
      response.status === 504 ||
      (response.status === 500 && (!payload || typeof payload === 'string'));
    const message =
      (payload && typeof payload === 'object' && payload.message) ||
      (isProxyDown
        ? 'Backend server is unreachable on http://localhost:8080. Please start the Spring Boot backend.'
        : null) ||
      (typeof payload === 'string' && payload) ||
      `Request failed with status ${response.status}`;
    const validationErrors =
      payload && typeof payload === 'object' ? payload.validationErrors || null : null;
    throw new ApiError(message, response.status, validationErrors);
  }

  return payload;
}

export const healthApi = {
  async check() {
    const response = await fetch(`${API_BASE_URL}/api/health`);
    const payload = await response.json().catch(() => null);
    if (payload && typeof payload === 'object' && payload.checks) {
      return payload;
    }
    throw new ApiError(
      (payload && payload.message) || 'Backend API unreachable',
      response.status
    );
  },
};

export const authApi = {
  register(data) {
    return request('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  login(data) {
    return request('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  refresh(refreshToken) {
    return request('/api/auth/refresh', {
      method: 'POST',
      body: JSON.stringify({ refreshToken }),
    });
  },
  logout(refreshToken) {
    return fetch(`${API_BASE_URL}/api/auth/logout`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: refreshToken || '' }),
    }).catch(() => {});
  },
  me() {
    return request('/api/auth/me', {
      method: 'GET',
    });
  },
};

export const documentsApi = {
  list() {
    return request('/api/documents', {
      method: 'GET',
    });
  },
  get(id) {
    return request(`/api/documents/${id}`, {
      method: 'GET',
    });
  },
  remove(id) {
    return request(`/api/documents/${id}`, {
      method: 'DELETE',
    });
  },
  async fetchPdfBytes(id) {
    const runFetch = async () => {
      const token = getStoredToken();
      const headers = new Headers();
      if (token) {
        headers.set('Authorization', `Bearer ${token}`);
      }
      return fetch(`${API_BASE_URL}/api/documents/${id}/file`, { headers });
    };

    let response = await runFetch();
    if (response.status === 401) {
      const refreshed = await tryRefreshAccessToken();
      if (refreshed) {
        response = await runFetch();
      }
    }
    if (!response.ok) {
      const payload = await response.json().catch(() => null);
      if (response.status === 401 && onUnauthorizedHandler) {
        onUnauthorizedHandler();
      }
      throw new ApiError(
        (payload && payload.message) || `Unable to load PDF (${response.status})`,
        response.status
      );
    }
    return response.arrayBuffer();
  },
  upload(file, onProgress, allowedRoles = 'ROLE_USER,ROLE_ADMIN') {
    return new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open('POST', `${API_BASE_URL}/api/documents/upload`);

      const token = getStoredToken();
      if (token) {
        xhr.setRequestHeader('Authorization', `Bearer ${token}`);
      }

      xhr.upload.onprogress = (event) => {
        if (event.lengthComputable && typeof onProgress === 'function') {
          const percent = Math.round((event.loaded / event.total) * 100);
          onProgress(percent);
        }
      };

      xhr.onload = () => {
        let payload = null;
        try {
          payload = xhr.responseText ? JSON.parse(xhr.responseText) : null;
        } catch {
          payload = null;
        }

        if (xhr.status >= 200 && xhr.status < 300) {
          resolve(payload);
          return;
        }

        if (xhr.status === 401 && onUnauthorizedHandler) {
          onUnauthorizedHandler();
        }
        const message =
          (payload && payload.message) || `Upload failed with status ${xhr.status}`;
        reject(new ApiError(message, xhr.status, payload?.validationErrors || null));
      };

      xhr.onerror = () => {
        reject(new ApiError('Network error while uploading PDF document', 0));
      };

      const formData = new FormData();
      formData.append('file', file);
      if (allowedRoles) {
        formData.append('allowedRoles', allowedRoles);
      }
      xhr.send(formData);
    });
  },
};

export const ragApi = {
  query({ question, topK = 5, documentId = null }) {
    return request('/api/rag/query', {
      method: 'POST',
      body: JSON.stringify({
        question,
        topK,
        documentId: documentId || null,
      }),
    });
  },
  history() {
    return request('/api/rag/history', {
      method: 'GET',
    });
  },
  feedback(queryId, feedback) {
    return request(`/api/rag/history/${queryId}/feedback`, {
      method: 'POST',
      body: JSON.stringify({ feedback }),
    });
  },
};

export const adminApi = {
  auditLogs() {
    return request('/api/admin/audit-logs', {
      method: 'GET',
    });
  },
};
