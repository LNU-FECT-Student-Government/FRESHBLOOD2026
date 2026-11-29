"use client";

import type { PropsWithChildren } from "react";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import type { AuthResponse, User } from "@/types/api";
import { api } from "@/utils/api";

const STORAGE_KEY = "campus.auth";

interface AuthState {
    /** false, поки не прочитали збережену сесію (щоб не мигало «Увійти»). */
    ready: boolean;
    user: User | null;
    token: string | null;
    login: (email: string, password: string) => Promise<void>;
    register: (email: string, password: string, displayName: string) => Promise<void>;
    logout: () => void;
}

const AuthContext = createContext<AuthState | null>(null);

const readSession = (): AuthResponse | null => {
    try {
        const raw = localStorage.getItem(STORAGE_KEY);
        if (!raw) return null;
        const session = JSON.parse(raw) as AuthResponse;
        return new Date(session.expiresAt) > new Date() ? session : null;
    } catch {
        return null;
    }
};

const writeSession = (session: AuthResponse | null) => {
    try {
        if (session) localStorage.setItem(STORAGE_KEY, JSON.stringify(session));
        else localStorage.removeItem(STORAGE_KEY);
    } catch {
        // Сховище недоступне (приватний режим) — сесія житиме до перезавантаження.
    }
};

export const AuthProvider = ({ children }: PropsWithChildren) => {
    const [ready, setReady] = useState(false);
    const [session, setSession] = useState<AuthResponse | null>(null);

    useEffect(() => {
        setSession(readSession());
        setReady(true);
    }, []);

    const save = useCallback((next: AuthResponse | null) => {
        writeSession(next);
        setSession(next);
    }, []);

    const value = useMemo<AuthState>(
        () => ({
            ready,
            user: session?.user ?? null,
            token: session?.accessToken ?? null,
            login: async (email, password) => save(await api.login(email, password)),
            register: async (email, password, displayName) => save(await api.register(email, password, displayName)),
            logout: () => save(null),
        }),
        [ready, session, save],
    );

    return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export const useAuth = () => {
    const ctx = useContext(AuthContext);
    if (!ctx) throw new Error("useAuth must be used within AuthProvider");
    return ctx;
};
