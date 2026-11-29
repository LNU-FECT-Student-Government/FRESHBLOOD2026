"use client";

import { useEffect, useState } from "react";
import { Link as AriaLink } from "react-aria-components";
import { Badge } from "@/components/base/badges/badges";
import { Button } from "@/components/base/buttons/button";
import { BookingDialog } from "@/components/campus/booking-dialog";
import { Notice, PageTitle } from "@/components/campus/ui";
import { useNow } from "@/hooks/use-now";
import { useRequest } from "@/hooks/use-request";
import { useAuth } from "@/providers/auth";
import type { Reservation } from "@/types/api";
import { api } from "@/utils/api";
import { fmtDate, fmtRange } from "@/utils/format";
import { minutesOf, toISODate } from "@/utils/schedule";

export default function BookingsPage() {
    const { ready, token, logout } = useAuth();
    const now = useNow();
    const [creating, setCreating] = useState(false);
    const [editing, setEditing] = useState<Reservation | null>(null);
    const [actionError, setActionError] = useState<string | null>(null);

    const list = useRequest(token ? () => api.myReservations(token) : null, [token]);

    // Токен прострочений або акаунт видалено — виходимо.
    useEffect(() => {
        if (list.status === 401) logout();
    }, [list.status, logout]);

    if (!ready || !now) return null;

    if (!token) {
        return (
            <>
                <PageTitle title="Мої бронювання" />
                <p className="mb-4 text-tertiary">Увійдіть, щоб бронювати аудиторії.</p>
                <Button href="/login?next=/bookings" size="md">
                    Увійти
                </Button>
            </>
        );
    }

    const today = toISODate(now);
    const all = list.data ?? [];
    const upcoming = all.filter((r) => r.status !== "CANCELLED" && new Date(r.endsAt) > now).sort((a, b) => a.startsAt.localeCompare(b.startsAt));
    const past = all.filter((r) => !upcoming.includes(r));

    const cancel = async (r: Reservation) => {
        setActionError(null);
        try {
            await api.cancelReservation(token, r.id);
            list.reload();
        } catch (e) {
            setActionError((e as Error).message);
        }
    };

    return (
        <>
            <PageTitle
                title="Мої бронювання"
                action={
                    <Button size="md" onClick={() => setCreating(true)}>
                        Забронювати
                    </Button>
                }
            />

            {list.error && <Notice tone="error">{list.error}</Notice>}
            {actionError && <Notice tone="error">{actionError}</Notice>}
            {list.loading && !list.data && <Notice>Завантаження…</Notice>}

            {list.data && (
                <>
                    {upcoming.length === 0 ? <Notice>Активних бронювань немає.</Notice> : <ReservationList items={upcoming} onEdit={setEditing} onCancel={cancel} />}
                    {past.length > 0 && (
                        <section className="mt-10">
                            <h2 className="mb-2 text-sm font-semibold text-secondary">Минулі та скасовані</h2>
                            <ReservationList items={past} />
                        </section>
                    )}
                </>
            )}

            <BookingDialog isOpen={creating} onOpenChange={setCreating} today={today} onSaved={list.reload} />
            <BookingDialog
                isOpen={editing !== null}
                onOpenChange={(open) => !open && setEditing(null)}
                today={today}
                reservation={editing ?? undefined}
                onSaved={list.reload}
            />
        </>
    );
}

const ReservationList = ({ items, onEdit, onCancel }: { items: Reservation[]; onEdit?: (r: Reservation) => void; onCancel?: (r: Reservation) => void }) => (
    <ul className="divide-y divide-secondary border-y border-secondary">
        {items.map((r) => {
            const start = new Date(r.startsAt);
            const end = new Date(r.endsAt);
            return (
                <li key={r.id} className="flex flex-wrap items-center gap-x-6 gap-y-2 py-4">
                    <div className="min-w-0 flex-1">
                        <p className="font-semibold text-primary">
                            {r.purpose || "Без опису"}
                            {r.status === "CONFLICTED" && (
                                <Badge size="sm" color="warning" className="ml-2 align-middle">
                                    Конфлікт
                                </Badge>
                            )}
                            {r.status === "CANCELLED" && (
                                <Badge size="sm" color="gray" className="ml-2 align-middle">
                                    Скасовано
                                </Badge>
                            )}
                        </p>
                        <p className="text-sm text-tertiary">
                            {fmtDate(toISODate(start))}, {fmtRange(minutesOf(start), minutesOf(end))} ·{" "}
                            <AriaLink href={`/rooms/${r.roomId}`} className="text-secondary underline-offset-2 hover:underline">
                                {r.roomName}
                            </AriaLink>
                        </p>
                        {r.status === "CONFLICTED" && <p className="mt-1 text-sm text-warning-primary">На цей час з'явилась пара після оновлення розкладу. Перенесіть бронювання.</p>}
                    </div>
                    {onEdit && onCancel && (
                        <div className="flex gap-2">
                            <Button size="sm" color="secondary" onClick={() => onEdit(r)}>
                                {r.status === "CONFLICTED" ? "Перенести" : "Змінити"}
                            </Button>
                            <Button size="sm" color="tertiary" onClick={() => onCancel(r)}>
                                Скасувати
                            </Button>
                        </div>
                    )}
                </li>
            );
        })}
    </ul>
);
