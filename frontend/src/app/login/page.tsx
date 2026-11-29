"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { ButtonGroup, ButtonGroupItem } from "@/components/base/button-group/button-group";
import { Button } from "@/components/base/buttons/button";
import { Input } from "@/components/base/input/input";
import { Notice } from "@/components/campus/ui";
import { useAuth } from "@/providers/auth";

export default function LoginPage() {
    const auth = useAuth();
    const router = useRouter();
    const [mode, setMode] = useState<"login" | "register">("login");
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [displayName, setDisplayName] = useState("");
    const [error, setError] = useState<string | null>(null);
    const [submitting, setSubmitting] = useState(false);

    const isRegister = mode === "register";
    const canSubmit = email.includes("@") && password.length >= (isRegister ? 10 : 1) && (!isRegister || displayName.trim().length > 0);

    const submit = async () => {
        setSubmitting(true);
        setError(null);
        try {
            if (isRegister) await auth.register(email.trim(), password, displayName.trim());
            else await auth.login(email.trim(), password);
            // Повертаємо туди, звідки прийшли (?next=/rooms/...), лише в межах сайту.
            const next = new URLSearchParams(window.location.search).get("next");
            router.push(next?.startsWith("/") && !next.startsWith("//") ? next : "/bookings");
        } catch (e) {
            setError((e as Error).message);
        } finally {
            setSubmitting(false);
        }
    };

    return (
        <form
            className="mx-auto flex max-w-sm flex-col gap-4 pt-6"
            onSubmit={(e) => {
                e.preventDefault();
                if (canSubmit && !submitting) submit();
            }}
        >
            <h1 className="text-display-xs font-semibold text-primary">{isRegister ? "Реєстрація" : "Вхід"}</h1>

            <ButtonGroup size="sm" selectedKeys={[mode]} onSelectionChange={(k) => k.size && setMode([...k][0] as "login" | "register")} disallowEmptySelection>
                <ButtonGroupItem id="login">Вхід</ButtonGroupItem>
                <ButtonGroupItem id="register">Реєстрація</ButtonGroupItem>
            </ButtonGroup>

            {isRegister && <Input label="Ім'я" autoComplete="name" value={displayName} onChange={setDisplayName} maxLength={120} />}
            <Input label="Email" type="email" autoComplete="email" value={email} onChange={setEmail} />
            <Input
                label="Пароль"
                type="password"
                autoComplete={isRegister ? "new-password" : "current-password"}
                value={password}
                onChange={setPassword}
                maxLength={72}
                hint={isRegister ? "Від 10 до 72 символів" : undefined}
            />

            {error && <Notice tone="error">{error}</Notice>}

            <Button type="submit" size="md" isDisabled={!canSubmit} isLoading={submitting}>
                {isRegister ? "Зареєструватися" : "Увійти"}
            </Button>
        </form>
    );
}
