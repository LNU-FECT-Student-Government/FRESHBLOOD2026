"use client";

import type { PropsWithChildren } from "react";
import { usePathname } from "next/navigation";
import { Button as AriaButton, Link as AriaLink } from "react-aria-components";
import { useRequest } from "@/hooks/use-request";
import { useAuth } from "@/providers/auth";
import { api } from "@/utils/api";
import { cx } from "@/utils/cx";
import { fmtInstant } from "@/utils/format";

const NAV = [
    { href: "/", label: "Аудиторії" },
    { href: "/bookings", label: "Мої бронювання" },
];

const isActive = (pathname: string, href: string) => (href === "/" ? pathname === "/" || pathname.startsWith("/rooms") : pathname.startsWith(href));

/** Статус синхронізації розкладу з деканату (GET /api/source-status). */
const SourceStatus = () => {
    const { data } = useRequest(() => api.sourceStatus(), []);
    if (!data) return null;
    const text =
        data.status === "NOT_CONFIGURED"
            ? "Розклад очікує першої синхронізації"
            : data.status === "ERROR"
              ? `Розклад: помилка, дані від ${data.lastSuccessAt ? fmtInstant(data.lastSuccessAt) : "—"}`
              : `Розклад оновлено ${data.lastSuccessAt ? fmtInstant(data.lastSuccessAt) : "—"}`;
    return <p className={cx("text-xs whitespace-nowrap", data.status === "ERROR" ? "text-warning-primary" : "text-quaternary")}>{text}</p>;
};

const Account = () => {
    const { ready, user, logout } = useAuth();
    if (!ready) return null;
    if (!user) {
        return (
            <AriaLink href="/login" className="text-sm font-semibold whitespace-nowrap text-brand-secondary hover:text-brand-secondary_hover">
                Увійти
            </AriaLink>
        );
    }
    return (
        <div className="flex items-center gap-3 text-sm whitespace-nowrap">
            <span className="text-secondary max-sm:hidden">{user.displayName}</span>
            <AriaButton onPress={logout} className="cursor-pointer font-semibold text-tertiary hover:text-secondary">
                Вийти
            </AriaButton>
        </div>
    );
};

export const AppShell = ({ children }: PropsWithChildren) => {
    const pathname = usePathname();

    return (
        <div className="min-h-dvh bg-primary">
            <header className="sticky top-0 z-30 border-b border-secondary bg-primary">
                <div className="mx-auto flex max-w-6xl items-center gap-6 px-4 md:px-8">
                    <AriaLink href="/" className="shrink-0 py-4 text-md font-semibold text-primary max-sm:hidden">
                        Campus Booking
                    </AriaLink>
                    <nav className="flex flex-1 gap-1 overflow-x-auto py-2">
                        {NAV.map((item) => (
                            <AriaLink
                                key={item.href}
                                href={item.href}
                                className={cx(
                                    "rounded-md px-3 py-2 text-sm font-semibold whitespace-nowrap outline-focus-ring transition duration-100 ease-linear focus-visible:outline-2",
                                    isActive(pathname, item.href) ? "bg-secondary text-primary" : "text-tertiary hover:bg-primary_hover hover:text-secondary",
                                )}
                            >
                                {item.label}
                            </AriaLink>
                        ))}
                    </nav>
                    <div className="hidden md:block">
                        <SourceStatus />
                    </div>
                    <Account />
                </div>
            </header>
            <main className="mx-auto w-full max-w-6xl px-4 py-6 md:px-8 md:py-8">{children}</main>
        </div>
    );
};
