const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');
const TOKEN_STORAGE_KEY = 'enterprise_rag_token';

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

let onUnauthorizedHandler = null;

export function registerUnauthorizedHandler(handler) {
  onUnauthorizedHandler = handler;
}

async function request(path, options = {}) {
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
  upload(file, onProgress) {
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
};
