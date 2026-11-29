import { cx } from "@/utils/cx";
import { fmtRange, fmtTime } from "@/utils/format";
import type { Busy } from "@/utils/schedule";
import { DAY_END, DAY_START } from "@/utils/schedule";

const pct = (m: number) => `${((Math.min(Math.max(m, DAY_START), DAY_END) - DAY_START) / (DAY_END - DAY_START)) * 100}%`;

export const busyColor = (b: Busy) => (b.kind === "class" ? "bg-utility-neutral-300" : b.kind === "conflict" ? "bg-utility-yellow-400" : "bg-utility-blue-400");

/** Смужка дня 08:30–21:00: сірим — пари, синім — бронювання. */
export const DayBar = ({ busy, now, className }: { busy: Busy[]; now?: number; className?: string }) => (
    <div className={cx("relative h-5 rounded bg-utility-green-100", className)}>
        {busy.map((b, i) => (
            <span
                key={i}
                title={`${fmtRange(b.start, b.end)} ${b.title}`}
                className={cx("absolute inset-y-0 rounded-sm", busyColor(b))}
                style={{ left: pct(b.start), right: `calc(100% - ${pct(b.end)})` }}
            />
        ))}
        {now !== undefined && now >= DAY_START && now < DAY_END && <span className="absolute -inset-y-1 w-0.5 bg-fg-primary" style={{ left: pct(now) }} />}
    </div>
);

export const DayBarScale = ({ className }: { className?: string }) => (
    <div className={cx("relative h-4 text-[11px] text-quaternary tabular-nums", className)}>
        {[510, 690, 890, 1080].map((m, i) => (
            <span key={m} className={cx("absolute", i > 0 && "-translate-x-1/2")} style={{ left: pct(m) }}>
                {fmtTime(m)}
            </span>
        ))}
        <span className="absolute right-0">21:00</span>
    </div>
);
