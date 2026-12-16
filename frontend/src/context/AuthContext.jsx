import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import {
  authApi,
  getStoredRefreshToken,
  getStoredToken,
  registerUnauthorizedHandler,
  setStoredRefreshToken,
  setStoredToken,
} from '../api/client';

const AuthContext = createContext(null);
const USER_STORAGE_KEY = 'enterprise_rag_user';

function loadStoredUser() {
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export function AuthProvider({ children }) {
  const [token, setToken] = useState(() => getStoredToken());
  const [user, setUser] = useState(() => loadStoredUser());
  const [initializing, setInitializing] = useState(() => Boolean(getStoredToken()));

  const persistSession = useCallback((authResponse) => {
    setStoredToken(authResponse.accessToken);
    if (authResponse.refreshToken) {
      setStoredRefreshToken(authResponse.refreshToken);
    }
    localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(authResponse.user));
    setToken(authResponse.accessToken);
    setUser(authResponse.user);
  }, []);

  const logout = useCallback(() => {
    const refreshToken = getStoredRefreshToken();
    if (refreshToken) {
      authApi.logout(refreshToken);
    }
    setStoredToken(null);
    setStoredRefreshToken(null);
    localStorage.removeItem(USER_STORAGE_KEY);
    setToken(null);
    setUser(null);
  }, []);

  useEffect(() => {
    registerUnauthorizedHandler(logout);
    return () => registerUnauthorizedHandler(null);
  }, [logout]);

  useEffect(() => {
    let active = true;
    const existingToken = getStoredToken();
    if (!existingToken) {
      setInitializing(false);
      return;
    }

    authApi
      .me()
      .then((profile) => {
        if (!active) return;
        setUser(profile);
        localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(profile));
      })
      .catch(() => {
        if (!active) return;
        logout();
      })
      .finally(() => {
        if (active) setInitializing(false);
      });

    return () => {
      active = false;
    };
  }, [logout]);

  const login = useCallback(
    async (credentials) => {
      const response = await authApi.login(credentials);
      persistSession(response);
      return response;
    },
    [persistSession]
  );

  const register = useCallback(
    async (payload) => {
      const response = await authApi.register(payload);
      persistSession(response);
      return response;
    },
    [persistSession]
  );

  const value = useMemo(
    () => ({
      token,
      user,
      initializing,
      isAuthenticated: Boolean(token && user),
      isAdmin: user?.role === 'ROLE_ADMIN',
      login,
      register,
      logout,
    }),
    [token, user, initializing, login, register, logout]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return ctx;
}
