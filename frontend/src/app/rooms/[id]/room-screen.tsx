"use client";

import { useState } from "react";
import { ArrowLeft } from "@untitledui/icons";
import { useParams, useRouter } from "next/navigation";
import { Badge } from "@/components/base/badges/badges";
import { ButtonGroup, ButtonGroupItem } from "@/components/base/button-group/button-group";
import { Button } from "@/components/base/buttons/button";
import { BookingDialog } from "@/components/campus/booking-dialog";
import { busyColor } from "@/components/campus/day-bar";
import type { Slot } from "@/components/campus/ui";
import { Notice } from "@/components/campus/ui";
import { useNow } from "@/hooks/use-now";
import { useRequest } from "@/hooks/use-request";
import { useAuth } from "@/providers/auth";
import { api } from "@/utils/api";
import { cx } from "@/utils/cx";
import { DAY_SHORT, fmtRange, fmtTime } from "@/utils/format";
import { PAIRS, PARITY_LABEL, addDays, busyOnDay, minutesOf, mondayOf, overlaps, parseISODate, toISODate, weekTypeOf, weekdayOf } from "@/utils/schedule";

export const RoomScreen = () => {
    const { id } = useParams<{ id: string }>();
    const router = useRouter();
    const { user } = useAuth();
    const now = useNow();
    const [week, setWeek] = useState<"this" | "next">("this");
    const [booking, setBooking] = useState<Partial<Slot> | null>(null);

    const today = now ? toISODate(now) : null;
    const monday = today ? addDays(mondayOf(today), week === "next" ? 7 : 0) : null;

    const room = useRequest(() => api.room(id), [id]);
    const calendar = useRequest(monday ? () => api.calendar(id, parseISODate(monday), parseISODate(addDays(monday, 7))) : null, [id, monday]);

    if (!now || !today || !monday) return null;
    if (room.error) return <Notice tone="error">{room.error}</Notice>;
    if (!room.data) return <Notice>Завантаження…</Notice>;

    const r = room.data;
    const minute = minutesOf(now);
    const days = Array.from({ length: 6 }, (_, i) => addDays(monday, i));
    const busyByDay = Object.fromEntries(days.map((d) => [d, busyOnDay(calendar.data ?? [], d)]));
    const visibleDays = days.filter((d) => weekdayOf(d) < 6 || busyByDay[d].length > 0);

    const book = (slot: Partial<Slot>) => (user ? setBooking(slot) : router.push(`/login?next=/rooms/${id}`));

    const details = [
        r.building,
        r.floor !== null && `${r.floor} поверх`,
        r.capacity && `${r.capacity} місць`,
        r.projector && "проєктор",
        r.outlets && "розетки",
        r.board && "дошка",
    ].filter(Boolean);

    return (
        <>
            <Button href="/" color="link-gray" size="sm" iconLeading={ArrowLeft} className="mb-4">
                Аудиторії
            </Button>

            <div className="mb-6 flex flex-wrap items-start justify-between gap-4">
                <div>
                    <h1 className="text-display-xs font-semibold text-primary">{r.name}</h1>
                    {details.length > 0 && <p className="mt-1 text-sm text-tertiary">{details.join(" · ")}</p>}
                    {r.notes && <p className="mt-1 text-sm text-secondary">{r.notes}</p>}
                </div>
                <Button size="md" onClick={() => book({ roomId: r.id })}>
                    Забронювати
                </Button>
            </div>

            <div className="mb-3 flex items-center gap-3">
                <ButtonGroup size="sm" selectedKeys={[week]} onSelectionChange={(k) => k.size && setWeek([...k][0] as "this" | "next")} disallowEmptySelection>
                    <ButtonGroupItem id="this">Цей тиждень</ButtonGroupItem>
                    <ButtonGroupItem id="next">Наступний</ButtonGroupItem>
                </ButtonGroup>
                <Badge>{PARITY_LABEL[weekTypeOf(monday)]}</Badge>
            </div>

            {calendar.error && <Notice tone="error">{calendar.error}</Notice>}

            <div className="overflow-x-auto">
                <table className="w-full min-w-[640px] table-fixed border-collapse text-sm">
                    <thead>
                        <tr>
                            <th className="w-16" />
                            {visibleDays.map((d) => (
                                <th key={d} className={cx("px-1 pb-2 text-left font-semibold", d === today ? "text-brand-secondary" : "text-secondary")}>
                                    {DAY_SHORT[weekdayOf(d) - 1]} {parseISODate(d).getDate()}
                                </th>
                            ))}
                        </tr>
                    </thead>
                    <tbody>
                        {PAIRS.map((pair) => (
                            <tr key={pair.n} className="border-t border-secondary">
                                <td className="py-1 pr-2 align-top text-xs text-quaternary tabular-nums">
                                    {pair.n}
                                    <br />
                                    {fmtTime(pair.start)}
                                </td>
                                {visibleDays.map((d) => {
                                    const items = busyByDay[d].filter((b) => overlaps(b, pair));
                                    const past = d < today || (d === today && pair.end <= minute);
                                    return (
                                        <td key={d} className="h-14 p-1 align-top">
                                            {items.map((b, i) => (
                                                <div key={i} title={`${fmtRange(b.start, b.end)} ${b.title}`} className={cx("mb-0.5 rounded px-1.5 py-1 text-xs leading-tight text-primary", busyColor(b))}>
                                                    <p className="line-clamp-2 font-medium">{b.title}</p>
                                                </div>
                                            ))}
                                            {items.length === 0 && !past && calendar.data && (
                                                <button
                                                    onClick={() => book({ roomId: r.id, date: d, start: pair.start, end: pair.end })}
                                                    className="size-full cursor-pointer rounded text-xs text-transparent transition duration-100 ease-linear hover:bg-utility-green-50 hover:text-utility-green-700"
                                                >
                                                    + забронювати
                                                </button>
                                            )}
                                        </td>
                                    );
                                })}
                            </tr>
                        ))}
                    </tbody>
                </table>
            </div>

            <BookingDialog
                isOpen={booking !== null}
                onOpenChange={(open) => !open && setBooking(null)}
                today={today}
                initial={booking ?? undefined}
                onSaved={calendar.reload}
            />
        </>
    );
};
