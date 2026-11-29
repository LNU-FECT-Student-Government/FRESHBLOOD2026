import { parseISODate, weekdayOf } from "./schedule";

export const fmtTime = (minute: number) => `${String(Math.floor(minute / 60)).padStart(2, "0")}:${String(minute % 60).padStart(2, "0")}`;

export const fmtRange = (start: number, end: number) => `${fmtTime(start)}–${fmtTime(end)}`;

export const DAY_SHORT = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд"];

const dateFormat = new Intl.DateTimeFormat("uk-UA", { day: "numeric", month: "long" });
const dateTimeFormat = new Intl.DateTimeFormat("uk-UA", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });

/** «Пн, 30 листопада» */
export const fmtDate = (iso: string) => `${DAY_SHORT[weekdayOf(iso) - 1]}, ${dateFormat.format(parseISODate(iso))}`;

/** ISO-instant → «30 лист., 11:02» */
export const fmtInstant = (instant: string) => dateTimeFormat.format(new Date(instant));
