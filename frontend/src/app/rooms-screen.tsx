"use client";

import { useEffect, useState } from "react";
import { Link as AriaLink } from "react-aria-components";
import { Badge } from "@/components/base/badges/badges";
import { Button } from "@/components/base/buttons/button";
import { ButtonGroup, ButtonGroupItem } from "@/components/base/button-group/button-group";
import { Checkbox } from "@/components/base/checkbox/checkbox";
import { Input } from "@/components/base/input/input";
import { DayBar, DayBarScale } from "@/components/campus/day-bar";
import { Notice, PageTitle } from "@/components/campus/ui";
import { useNow } from "@/hooks/use-now";
import { useRequest } from "@/hooks/use-request";
import type { RoomFilters } from "@/types/api";
import { api } from "@/utils/api";
import { cx } from "@/utils/cx";
import { DAY_SHORT, fmtRange, fmtTime } from "@/utils/format";
import type { Busy } from "@/utils/schedule";
import { DAY_END, DAY_START, PARITY_LABEL, addDays, busyOnDay, freeWindows, minutesOf, nextWorkdays, parseISODate, statusAt, toISODate, weekTypeOf, weekdayOf } from "@/utils/schedule";

export const RoomsScreen = () => {
    const now = useNow();
    const [day, setDay] = useState<string | null>(null);
    const [building, setBuilding] = useState("all");
    const [buildings, setBuildings] = useState<string[]>([]);
    const [minCapacity, setMinCapacity] = useState("");
    const [equipment, setEquipment] = useState({ projector: false, outlets: false, board: false });
    const [query, setQuery] = useState("");
    const [onlyFree, setOnlyFree] = useState(false);

    // Фільтри, які підтримує GET /api/rooms. Пошук за назвою — на клієнті.
    const filters: RoomFilters = {
        building: building === "all" ? undefined : building,
        minCapacity: Number(minCapacity) || undefined,
        projector: equipment.projector || undefined,
        outlets: equipment.outlets || undefined,
        board: equipment.board || undefined,
    };
    const rooms = useRequest(() => api.rooms(filters), [JSON.stringify(filters)]);

    // Список корпусів беремо з даних (без фільтра за корпусом).
    useEffect(() => {
        if (building === "all" && rooms.data) setBuildings([...new Set(rooms.data.map((r) => r.building).filter((b): b is string => !!b))].sort());
    }, [rooms.data, building]);

    const today = now ? toISODate(now) : null;
    const date = day ?? (today ? nextWorkdays(today, 1)[0] : null);

    const calendars = useRequest(
        rooms.data && date ? () => Promise.all(rooms.data!.map((r) => api.calendar(r.id, parseISODate(date), parseISODate(addDays(date, 1))))) : null,
        [rooms.data, date],
    );

    if (!now || !today || !date) return null;

    const minute = minutesOf(now);
    const isLive = date === today && minute < DAY_END;

    const rows = (rooms.data ?? [])
        .map((room, i) => {
            const busy = calendars.data?.[i] ? busyOnDay(calendars.data[i], date) : [];
            return { room, busy, status: isLive ? statusAt(busy, Math.max(minute, DAY_START)) : null };
        })
        .filter(({ room, status }) => room.name.toLowerCase().includes(query.trim().toLowerCase()) && (!onlyFree || !status || status.free));

    return (
        <>
            <PageTitle title="Аудиторії" />

            <div className="mb-4 flex justify-between gap-3 overflow-x-auto">
                <div className="flex gap-1.5">
                    {nextWorkdays(today, 6).map((iso) => (
                        <Button key={iso} onClick={() => setDay(iso)} color={iso === date ? "primary" : "secondary"}>
                            {iso === today ? "Сьогодні" : `${DAY_SHORT[weekdayOf(iso) - 1]} ${parseISODate(iso).getDate()}`}
                        </Button>
                    ))}
                </div>
                <Badge className="shrink-0 self-center">{PARITY_LABEL[weekTypeOf(date)]}</Badge>
            </div>

            <div className="mb-6 flex flex-wrap items-center gap-3">
                {buildings.length > 1 && (
                    <ButtonGroup size="sm" selectedKeys={[building]} onSelectionChange={(k) => k.size && setBuilding(String([...k][0]))} disallowEmptySelection>
                        <ButtonGroupItem id="all">Усі</ButtonGroupItem>
                        {buildings.map((b) => (
                            <ButtonGroupItem key={b} id={b}>
                                {b}
                            </ButtonGroupItem>
                        ))}
                    </ButtonGroup>
                )}
                <Input size="sm" placeholder="Назва" aria-label="Назва аудиторії" value={query} onChange={setQuery} className="w-32" />
                <Input size="sm" type="number" placeholder="Від N місць" aria-label="Мінімум місць" value={minCapacity} onChange={setMinCapacity} className="w-32" />
                <Checkbox label="Проєктор" isSelected={equipment.projector} onChange={(projector) => setEquipment((e) => ({ ...e, projector }))} />
                <Checkbox label="Розетки" isSelected={equipment.outlets} onChange={(outlets) => setEquipment((e) => ({ ...e, outlets }))} />
                <Checkbox label="Дошка" isSelected={equipment.board} onChange={(board) => setEquipment((e) => ({ ...e, board }))} />
                {isLive && <Checkbox label="Вільні зараз" isSelected={onlyFree} onChange={setOnlyFree} />}
            </div>

            {rooms.error ? (
                <Notice tone="error">{rooms.error}</Notice>
            ) : rooms.loading && !rooms.data ? (
                <Notice>Завантаження…</Notice>
            ) : rows.length === 0 ? (
                <Notice>Аудиторій не знайдено.</Notice>
            ) : (
                <>
                    <div className="hidden grid-cols-[7rem_1fr_16rem] gap-6 px-3 pb-2 md:grid">
                        <span />
                        <DayBarScale />
                        <span />
                    </div>
                    <ul className="divide-y divide-secondary border-y border-secondary">
                        {rows.map(({ room, busy, status }) => (
                            <li key={room.id}>
                                <AriaLink
                                    href={`/rooms/${room.id}`}
                                    className="grid grid-cols-[7rem_1fr] items-center gap-x-6 gap-y-2 px-3 py-3 outline-focus-ring transition duration-100 ease-linear hover:bg-primary_hover focus-visible:outline-2 md:grid-cols-[7rem_1fr_16rem]"
                                >
                                    <div>
                                        <p className="font-semibold text-primary">{room.name}</p>
                                        <p className="text-xs text-tertiary">{room.capacity ? `${room.capacity} місць` : room.building}</p>
                                    </div>
                                    <DayBar busy={busy} now={isLive ? minute : undefined} className="max-md:col-span-2 max-md:row-start-2" />
                                    {calendars.data ? <Status status={status} busy={busy} /> : <span />}
                                </AriaLink>
                            </li>
                        ))}
                    </ul>
                    {calendars.error && <Notice tone="error">{calendars.error}</Notice>}
                    <p className="mt-4 text-xs text-tertiary">
                        <Legend color="bg-utility-green-100" label="вільно" />
                        <Legend color="bg-utility-neutral-300" label="пара" />
                        <Legend color="bg-utility-blue-400" label="бронювання" />
                    </p>
                </>
            )}
        </>
    );
};

/** Сьогодні — «вільна до / зайнята до»; інший день — вільні проміжки. */
const Status = ({ status, busy }: { status: ReturnType<typeof statusAt> | null; busy: Busy[] }) => {
    if (status?.free) {
        return <p className="text-sm font-medium text-success-primary">{status.until >= DAY_END ? "Вільна до кінця дня" : `Вільна до ${fmtTime(status.until)}`}</p>;
    }
    if (status) {
        return (
            <p className="truncate text-sm text-secondary" title={status.item.title}>
                До {fmtTime(status.until)} · {status.item.title}
            </p>
        );
    }
    const free = freeWindows(busy);
    return <p className="truncate text-sm text-tertiary">{free.length ? `Вільна ${free.map((w) => fmtRange(w.start, w.end)).join(", ")}` : "Зайнята весь день"}</p>;
};

const Legend = ({ color, label }: { color: string; label: string }) => (
    <span className="mr-3 inline-flex items-center gap-1">
        <span className={cx("inline-block size-2.5 rounded-sm", color)} />
        {label}
    </span>
);
