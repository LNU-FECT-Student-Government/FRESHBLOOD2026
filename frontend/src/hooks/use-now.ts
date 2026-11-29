"use client";

import { useEffect, useState } from "react";

/** Поточний час, оновлюється щохвилини. До монтування — null, щоб не було розбіжності з SSR. */
export const useNow = () => {
    const [now, setNow] = useState<Date | null>(null);

    useEffect(() => {
        setNow(new Date());
        const id = window.setInterval(() => setNow(new Date()), 60_000);
        return () => window.clearInterval(id);
    }, []);

    return now;
};
