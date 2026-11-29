"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/utils/api";

/** Мінімальний fetch-хук: дані, помилка, завантаження і reload. `load = null` — нічого не робити. */
export const useRequest = <T>(load: (() => Promise<T>) | null, deps: unknown[]) => {
    const [data, setData] = useState<T | null>(null);
    const [error, setError] = useState<string | null>(null);
    const [status, setStatus] = useState<number | null>(null);
    const [loading, setLoading] = useState(load !== null);
    const [version, setVersion] = useState(0);

    useEffect(() => {
        if (!load) return;
        let cancelled = false;
        setLoading(true);
        setError(null);
        setStatus(null);
        load()
            .then((result) => !cancelled && setData(result))
            .catch((e: Error) => {
                if (cancelled) return;
                setError(e.message);
                setStatus(e instanceof ApiError ? e.status : null);
            })
            .finally(() => !cancelled && setLoading(false));
        return () => {
            cancelled = true;
        };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [...deps, version]);

    const reload = useCallback(() => setVersion((v) => v + 1), []);

    return { data, error, status, loading, reload };
};
