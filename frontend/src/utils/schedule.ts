import type { CalendarItem } from "@/types/api";

/** Дзвінки ЛНУ, хвилини від початку доби. */
export const PAIRS = [
    { n: 1, start: 510, end: 590 }, // 08:30–09:50
    { n: 2, start: 610, end: 690 }, // 10:10–11:30
    { n: 3, start: 710, end: 790 }, // 11:50–13:10
    { n: 4, start: 810, end: 890 }, // 13:30–14:50
    { n: 5, start: 905, end: 985 }, // 15:05–16:25
    { n: 6, start: 1000, end: 1080 }, // 16:40–18:00
    { n: 7, start: 1090, end: 1170 }, // 18:10–19:30
    { n: 8, start: 1180, end: 1260 }, // 19:40–21:00
] as const;

export const DAY_START = 510;
export const DAY_END = 1260;

/* ---------------------------------- Дати ---------------------------------- */

export const parseISODate = (iso: string) => {
    const [y, m, d] = iso.split("-").map(Number);
    return new Date(y, m - 1, d);
};

export const toISODate = (date: Date) =>
    `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;

export const addDays = (iso: string, days: number) => {
    const date = parseISODate(iso);
    date.setDate(date.getDate() + days);
    return toISODate(date);
};

/** 1 = понеділок … 7 = неділя */
export const weekdayOf = (iso: string) => parseISODate(iso).getDay() || 7;

export const mondayOf = (iso: string) => addDays(iso, 1 - weekdayOf(iso));

export const nextWorkdays = (iso: string, count: number) => {
    const days: string[] = [];
    for (let d = iso; days.length < count; d = addDays(d, 1)) if (weekdayOf(d) !== 7) days.push(d);
    return days;
};

export const minutesOf = (date: Date) => date.getHours() * 60 + date.getMinutes();

/** Локальна дата + хвилини → ISO-instant для API. */
export const toInstant = (iso: string, minute: number) => {
    const date = parseISODate(iso);
    date.setMinutes(minute);
    return date.toISOString();
};

/** Як у бекенді (ReservationTimePolicy): парний ISO-тиждень — знаменник, непарний — чисельник. */
export const weekTypeOf = (iso: string): "NUMERATOR" | "DENOMINATOR" => {
    const d = parseISODate(iso);
    const t = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()));
    t.setUTCDate(t.getUTCDate() + 4 - (t.getUTCDay() || 7));
    const week = Math.ceil(((t.getTime() - Date.UTC(t.getUTCFullYear(), 0, 1)) / 86_400_000 + 1) / 7);
    return week % 2 === 0 ? "DENOMINATOR" : "NUMERATOR";
};

export const PARITY_LABEL = { NUMERATOR: "Чисельник", DENOMINATOR: "Знаменник" } as const;

/* ------------------------------- Зайнятість -------------------------------- */

export interface Busy {
    start: number;
    end: number;
    kind: "class" | "reservation" | "conflict";
    title: string;
}

/** Елементи календаря → зайняті інтервали в межах дня `iso` (у хвилинах). Пари з чужого тижня бекенд не враховує — ми теж. */
export const busyOnDay = (items: CalendarItem[], iso: string): Busy[] => {
    const dayStart = parseISODate(iso).getTime();
    const busy: Busy[] = [];
    for (const item of items) {
        const startsAt = new Date(item.startsAt);
        if (item.kind === "CLASS" && item.weekType && item.weekType !== "BOTH" && item.weekType !== weekTypeOf(toISODate(startsAt))) continue;
        const start = Math.max(0, Math.round((startsAt.getTime() - dayStart) / 60_000));
        const end = Math.min(1440, Math.round((new Date(item.endsAt).getTime() - dayStart) / 60_000));
        if (end <= start) continue;
        busy.push({
            start,
            end,
            kind: item.kind === "CLASS" ? "class" : item.status === "CONFLICTED" ? "conflict" : "reservation",
            title: item.kind === "CLASS" ? (item.title ?? "Пара") : "Заброньовано",
        });
    }
    return busy.sort((a, b) => a.start - b.start);
};

export const overlaps = (a: { start: number; end: number }, b: { start: number; end: number }) => a.start < b.end && b.start < a.end;

const merge = (busy: Busy[]) => {
    const blocks: { start: number; end: number }[] = [];
    for (const b of busy) {
        const last = blocks[blocks.length - 1];
        if (last && b.start <= last.end) last.end = Math.max(last.end, b.end);
        else blocks.push({ start: b.start, end: b.end });
    }
    return blocks;
};

export const freeWindows = (busy: Busy[], from = DAY_START, to = DAY_END, minDuration = 40) => {
    const windows: { start: number; end: number }[] = [];
    let cursor = from;
    for (const block of merge(busy)) {
        if (block.end <= cursor) continue;
        if (block.start >= to) break;
        if (block.start > cursor) windows.push({ start: cursor, end: block.start });
        cursor = block.end;
    }
    if (cursor < to) windows.push({ start: cursor, end: to });
    return windows.filter((w) => w.end - w.start >= minDuration);
};

/** Стан у хвилину `minute`: що займає і до коли (з урахуванням суміжних зайнятостей), або до коли вільна. */
export const statusAt = (busy: Busy[], minute: number) => {
    const current = busy.find((b) => b.start <= minute && minute < b.end);
    if (current) {
        const block = merge(busy).find((b) => b.start <= minute && minute < b.end)!;
        return { free: false as const, item: current, until: block.end };
    }
    const next = busy.find((b) => b.start > minute);
    return { free: true as const, until: next ? next.start : DAY_END };
};
