/** Типи відповідей Campus Reservation API (див. backend/README.md, Swagger: /swagger-ui/index.html). */

export interface User {
    id: string;
    email: string;
    displayName: string;
    role: "STUDENT" | "ADMIN";
}

export interface AuthResponse {
    accessToken: string;
    tokenType: "Bearer";
    expiresAt: string;
    user: User;
}

export interface Room {
    id: string;
    name: string;
    building: string | null;
    floor: number | null;
    capacity: number | null;
    projector: boolean;
    outlets: boolean;
    board: boolean;
    notes: string | null;
    active: boolean;
}

export type WeekType = "BOTH" | "NUMERATOR" | "DENOMINATOR";

export interface CalendarItem {
    kind: "CLASS" | "RESERVATION";
    startsAt: string;
    endsAt: string;
    /** Назва пари; для бронювань — "Reserved" (хто бронював, API не розкриває). */
    title: string | null;
    weekType: WeekType | null;
    status: "ACTIVE" | "CONFLICTED" | null;
}

export type ReservationStatus = "ACTIVE" | "CONFLICTED" | "CANCELLED";

export interface Reservation {
    id: string;
    roomId: string;
    roomName: string;
    startsAt: string;
    endsAt: string;
    status: ReservationStatus;
    purpose: string | null;
    conflictReason: string | null;
    createdAt: string;
}

export interface ReservationRequest {
    roomId: string;
    startsAt: string;
    endsAt: string;
    purpose: string;
}

export interface SourceStatus {
    status: "NOT_CONFIGURED" | "RUNNING" | "OK" | "ERROR";
    lastAttemptAt: string | null;
    lastSuccessAt: string | null;
    message: string | null;
}

export interface RoomFilters {
    building?: string;
    minCapacity?: number;
    projector?: boolean;
    outlets?: boolean;
    board?: boolean;
}
