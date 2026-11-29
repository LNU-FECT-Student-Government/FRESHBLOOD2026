/** @type {import('next').NextConfig} */
const nextConfig = {
    output: "standalone",
    experimental: {
        optimizePackageImports: ["@untitledui/icons"],
        agentUpgrade: "security",
    },
};

export default nextConfig;
