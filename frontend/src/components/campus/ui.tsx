"use client";

import type { ReactNode } from "react";
import { Dialog, Modal, ModalOverlay } from "@/components/application/modals/modal";
import { Button } from "@/components/base/buttons/button";
import { Select } from "@/components/base/select/select";
import type { Room } from "@/types/api";
import { DAY_SHORT, fmtTime } from "@/utils/format";
import { DAY_END, PAIRS, PARITY_LABEL, nextWorkdays, parseISODate, weekTypeOf, weekdayOf } from "@/utils/schedule";

export const PageTitle = ({ title, action }: { title: string; action?: ReactNode }) => (
    <div className="mb-6 flex items-center justify-between gap-4">
        <h1 className="text-display-xs font-semibold text-primary">{title}</h1>
        {action}
    </div>
);

/** Повідомлення про помилку або порожній стан. */
export const Notice = ({ children, tone = "neutral" }: { children: ReactNode; tone?: "neutral" | "error" }) => (
    <p className={tone === "error" ? "text-sm text-error-primary" : "text-sm text-tertiary"}>{children}</p>
);

/* ---------------------------------- Діалог --------------------------------- */

interface FormDialogProps {
    isOpen: boolean;
    onOpenChange: (open: boolean) => void;
    title: string;
    children: ReactNode;
    submitLabel?: string;
    canSubmit?: boolean;
    submitting?: boolean;
    error?: string | null;
    onSubmit: () => void;
}

export const FormDialog = ({ isOpen, onOpenChange, title, children, submitLabel = "Зберегти", canSubmit = true, submitting, error, onSubmit }: FormDialogProps) => (
    <ModalOverlay isOpen={isOpen} onOpenChange={onOpenChange} isDismissable>
        <Modal className="max-w-md">
            <Dialog aria-label={title}>
                <form
                    className="flex flex-col gap-5 p-5 sm:p-6"
                    onSubmit={(e) => {
                        e.preventDefault();
                        if (canSubmit && !submitting) onSubmit();
                    }}
                >
                    <h2 className="text-lg font-semibold text-primary">{title}</h2>
                    {children}
                    {error && <Notice tone="error">{error}</Notice>}
                    <div className="flex justify-end gap-3">
                        <Button color="secondary" size="md" onClick={() => onOpenChange(false)}>
                            Скасувати
                        </Button>
                        <Button type="submit" size="md" isDisabled={!canSubmit} isLoading={submitting}>
                            {submitLabel}
                        </Button>
                    </div>
                </form>
            </Dialog>
        </Modal>
    </ModalOverlay>
);

/* ------------------------------- Поля слоту -------------------------------- */

const TIMES = Array.from(new Set([...PAIRS.flatMap((p) => [p.start, p.end]), ...Array.from({ length: 26 }, (_, i) => 510 + i * 30)]))
    .filter((m) => m <= DAY_END)
    .sort((a, b) => a - b)
    .map((m) => ({ id: String(m), label: fmtTime(m) }));

export interface Slot {
    roomId: string;
    date: string;
    start: number;
    end: number;
}

export const SlotFields = ({ value, onChange, rooms, today }: { value: Slot; onChange: (slot: Slot) => void; rooms: Room[]; today: string }) => {
    const days = nextWorkdays(today, 12).map((iso) => ({
        id: iso,
        label: `${DAY_SHORT[weekdayOf(iso) - 1]}, ${parseISODate(iso).getDate()}.${String(parseISODate(iso).getMonth() + 1).padStart(2, "0")}`,
        supportingText: PARITY_LABEL[weekTypeOf(iso)].toLowerCase(),
    }));

    return (
        <div className="grid grid-cols-2 gap-3">
            <Select.ComboBox
                className="col-span-2"
                label="Аудиторія"
                placeholder="Напр. 406/Т"
                items={rooms.map((r) => ({ id: r.id, label: r.name, supportingText: r.capacity ? `${r.capacity} місць` : undefined }))}
                selectedKey={value.roomId || null}
                onSelectionChange={(k) => k && onChange({ ...value, roomId: String(k) })}
            >
                {(item) => (
                    <Select.Item id={item.id} supportingText={item.supportingText}>
                        {item.label}
                    </Select.Item>
                )}
            </Select.ComboBox>
            <Select className="col-span-2" label="Дата" items={days} selectedKey={value.date} onSelectionChange={(k) => k && onChange({ ...value, date: String(k) })}>
                {(item) => (
                    <Select.Item id={item.id} supportingText={item.supportingText}>
                        {item.label}
                    </Select.Item>
                )}
            </Select>
            <Select
                label="З"
                items={TIMES}
                selectedKey={String(value.start)}
                onSelectionChange={(k) => {
                    const start = Number(k);
                    onChange({ ...value, start, end: value.end > start ? value.end : Math.min(start + 80, DAY_END) });
                }}
            >
                {(item) => <Select.Item id={item.id}>{item.label}</Select.Item>}
            </Select>
            <Select label="До" items={TIMES} selectedKey={String(value.end)} onSelectionChange={(k) => onChange({ ...value, end: Number(k) })}>
                {(item) => (
                    <Select.Item id={item.id} isDisabled={Number(item.id) <= value.start}>
                        {item.label}
                    </Select.Item>
                )}
            </Select>
        </div>
    );
};
