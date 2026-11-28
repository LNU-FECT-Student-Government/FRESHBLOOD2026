/** @type {import('next').NextConfig} */
const nextConfig = {
    experimental: {
        optimizePackageImports: ["@untitledui/icons"],
        agentUpgrade: "security",
    },
};

export default nextConfig;
