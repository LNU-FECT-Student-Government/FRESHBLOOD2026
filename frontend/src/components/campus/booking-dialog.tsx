"use client";

import { useEffect, useState } from "react";
import { Input } from "@/components/base/input/input";
import { useRequest } from "@/hooks/use-request";
import { useAuth } from "@/providers/auth";
import type { Reservation } from "@/types/api";
import { api } from "@/utils/api";
import { fmtRange } from "@/utils/format";
import { addDays, busyOnDay, minutesOf, overlaps, parseISODate, toISODate, toInstant } from "@/utils/schedule";
import type { Slot } from "./ui";
import { FormDialog, Notice, SlotFields } from "./ui";

interface BookingDialogProps {
    isOpen: boolean;
    onOpenChange: (open: boolean) => void;
    today: string;
    /** Початкові значення нового бронювання */
    initial?: Partial<Slot>;
    /** Бронювання, яке редагуємо */
    reservation?: Reservation;
    onSaved: () => void;
}

const slotFromReservation = (r: Reservation): Slot => {
    const start = new Date(r.startsAt);
    return { roomId: r.roomId, date: toISODate(start), start: minutesOf(start), end: minutesOf(new Date(r.endsAt)) };
};

export const BookingDialog = ({ isOpen, onOpenChange, today, initial, reservation, onSaved }: BookingDialogProps) => {
    const { token } = useAuth();
    const rooms = useRequest(isOpen ? () => api.rooms() : null, [isOpen]);
    const [slot, setSlot] = useState<Slot>({ roomId: "", date: today, start: 905, end: 985 });
    const [purpose, setPurpose] = useState("");
    const [error, setError] = useState<string | null>(null);
    const [submitting, setSubmitting] = useState(false);

    useEffect(() => {
        if (!isOpen) return;
        setSlot(reservation ? slotFromReservation(reservation) : { roomId: "", date: today, start: 905, end: 985, ...initial });
        setPurpose(reservation?.purpose ?? "");
        setError(null);
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [isOpen]);

    // Попередня перевірка за календарем аудиторії. Остаточно вирішує сервер (обмеження в БД).
    const calendar = useRequest(
        isOpen && slot.roomId ? () => api.calendar(slot.roomId, parseISODate(slot.date), parseISODate(addDays(slot.date, 1))) : null,
        [isOpen, slot.roomId, slot.date],
    );
    // Своє бронювання, яке зараз редагуємо, конфліктом не вважаємо.
    const own = reservation ? slotFromReservation(reservation) : null;
    const isOwn = (b: { kind: string; start: number; end: number }) =>
        !!own && b.kind !== "class" && own.roomId === slot.roomId && own.date === slot.date && own.start === b.start && own.end === b.end;
    const conflicts = busyOnDay(calendar.data ?? [], slot.date).filter((b) => overlaps(b, slot) && !isOwn(b));

    const submit = async () => {
        if (!token) return;
        setSubmitting(true);
        setError(null);
        const body = { roomId: slot.roomId, startsAt: toInstant(slot.date, slot.start), endsAt: toInstant(slot.date, slot.end), purpose: purpose.trim() };
        try {
            if (reservation) await api.updateReservation(token, reservation.id, body);
            else await api.createReservation(token, body);
            onSaved();
            onOpenChange(false);
        } catch (e) {
            setError((e as Error).message);
        } finally {
            setSubmitting(false);
        }
    };

    return (
        <FormDialog
            isOpen={isOpen}
            onOpenChange={onOpenChange}
            title={reservation ? "Змінити бронювання" : "Забронювати аудиторію"}
            submitLabel={reservation ? "Зберегти" : "Забронювати"}
            canSubmit={!!slot.roomId && slot.end > slot.start && conflicts.length === 0}
            submitting={submitting}
            error={error ?? rooms.error}
            onSubmit={submit}
        >
            <Input label="Мета" placeholder="Зустріч команди" value={purpose} onChange={setPurpose} maxLength={500} />
            <SlotFields value={slot} onChange={setSlot} rooms={rooms.data ?? []} today={today} />
            {conflicts.length > 0 && <Notice tone="error">Зайнято: {conflicts.map((c) => `${c.title} ${fmtRange(c.start, c.end)}`).join(", ")}</Notice>}
        </FormDialog>
    );
};
