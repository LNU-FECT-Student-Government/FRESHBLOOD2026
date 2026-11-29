import type { AuthResponse, CalendarItem, Reservation, ReservationRequest, Room, RoomFilters, SourceStatus } from "@/types/api";

export const API_URL = (process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080").replace(/\/$/, "");

/** Тексти помилок бекенду → українською. */
const MESSAGES: Record<string, string> = {
    "This time overlaps a class on the room schedule.": "На цей час в аудиторії пара.",
    "The requested time conflicts with another active reservation or the data already exists.": "Цей час уже заброньовано.",
    "Reservations cannot start in the past": "Не можна бронювати в минулому.",
    "endsAt must be later than startsAt": "Кінець має бути пізніше за початок.",
    "Email or password is incorrect.": "Неправильний email або пароль.",
    "An account with this email already exists.": "Акаунт з таким email уже існує.",
    "Room not found or inactive": "Аудиторію не знайдено.",
    "Room not found": "Аудиторію не знайдено.",
    "Reservation not found": "Бронювання не знайдено.",
};

const FIELD_MESSAGES: Record<string, string> = {
    email: "Некоректний email.",
    password: "Пароль має містити 10–72 символи.",
    displayName: "Вкажіть ім'я.",
    purpose: "Мета — до 500 символів.",
};

export class ApiError extends Error {
    constructor(
        public status: number,
        message: string,
    ) {
        super(message);
    }
}

interface ProblemDetail {
    status?: number;
    detail?: string;
    title?: string;
    errors?: { field: string; message: string }[];
}

const toMessage = (status: number, problem: ProblemDetail | null) => {
    if (problem?.errors?.length) return problem.errors.map((e) => FIELD_MESSAGES[e.field] ?? `${e.field}: ${e.message}`).join(" ");
    if (problem?.detail) return MESSAGES[problem.detail] ?? problem.detail;
    if (status === 401) return "Потрібно увійти.";
    if (status === 403) return "Немає доступу.";
    return `Помилка сервера (${status}).`;
};

const request = async <T>(path: string, options: { method?: string; body?: unknown; token?: string | null } = {}): Promise<T> => {
    let response: Response;
    try {
        response = await fetch(`${API_URL}${path}`, {
            method: options.method ?? "GET",
            headers: {
                ...(options.body !== undefined && { "Content-Type": "application/json" }),
                ...(options.token && { Authorization: `Bearer ${options.token}` }),
            },
            body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
        });
    } catch {
        throw new ApiError(0, `Немає зв'язку з API (${API_URL}).`);
    }

    if (!response.ok) {
        const problem = (await response.json().catch(() => null)) as ProblemDetail | null;
        throw new ApiError(response.status, toMessage(response.status, problem));
    }
    return (await response.json()) as T;
};

const query = (params: Record<string, string | number | boolean | undefined>) => {
    const search = new URLSearchParams();
    for (const [key, value] of Object.entries(params)) if (value !== undefined && value !== "") search.set(key, String(value));
    const s = search.toString();
    return s ? `?${s}` : "";
};

export const api = {
    login: (email: string, password: string) => request<AuthResponse>("/api/auth/login", { method: "POST", body: { email, password } }),
    register: (email: string, password: string, displayName: string) =>
        request<AuthResponse>("/api/auth/register", { method: "POST", body: { email, password, displayName } }),

    rooms: (filters: RoomFilters = {}) => request<Room[]>(`/api/rooms${query({ ...filters })}`),
    room: (id: string) => request<Room>(`/api/rooms/${id}`),
    calendar: (id: string, from: Date, to: Date) => request<CalendarItem[]>(`/api/rooms/${id}/calendar${query({ from: from.toISOString(), to: to.toISOString() })}`),

    sourceStatus: () => request<SourceStatus>("/api/source-status"),

    myReservations: (token: string) => request<Reservation[]>("/api/reservations", { token }),
    createReservation: (token: string, body: ReservationRequest) => request<Reservation>("/api/reservations", { method: "POST", body, token }),
    updateReservation: (token: string, id: string, body: ReservationRequest) => request<Reservation>(`/api/reservations/${id}`, { method: "PUT", body, token }),
    cancelReservation: (token: string, id: string) => request<Reservation>(`/api/reservations/${id}`, { method: "DELETE", token }),
};
