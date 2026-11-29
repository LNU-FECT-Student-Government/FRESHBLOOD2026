import type { Metadata, Viewport } from "next";
import { AppShell } from "@/components/campus/app-shell";
import { AuthProvider } from "@/providers/auth";
import { RouteProvider } from "@/providers/router-provider";
import { Theme } from "@/providers/theme";
import "@/styles/globals.css";

export const metadata: Metadata = {
    title: "Campus Booking",
    description: "Бронювання вільних аудиторій ФЕКТ поза парами",
};

export const viewport: Viewport = {
    themeColor: "#d92d20",
    colorScheme: "light dark",
};

export default function RootLayout({
    children,
}: Readonly<{
    children: React.ReactNode;
}>) {
    return (
        <html lang="uk" suppressHydrationWarning>
            <body className="bg-primary antialiased">
                <RouteProvider>
                    <Theme>
                        <AuthProvider>
                            <AppShell>{children}</AppShell>
                        </AuthProvider>
                    </Theme>
                </RouteProvider>
            </body>
        </html>
    );
}
