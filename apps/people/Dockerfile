# syntax=docker/dockerfile:1.7
FROM node:22-alpine AS deps
WORKDIR /app
COPY package*.json ./
# Persist npm's download cache even when the dependency layer must be rebuilt.
RUN --mount=type=cache,target=/root/.npm \
    if [ -f package-lock.json ]; then npm ci --prefer-offline --no-audit --no-fund; else npm install --prefer-offline --no-audit --no-fund; fi

FROM node:22-alpine AS build
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1
ARG NEXT_PUBLIC_EDUCATION_ADMIN_ORIGIN=""
ENV NEXT_PUBLIC_EDUCATION_ADMIN_ORIGIN=${NEXT_PUBLIC_EDUCATION_ADMIN_ORIGIN}
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN npm run build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1
RUN addgroup -S -g 10001 quantaedge && adduser -S -u 10001 -G quantaedge quantaedge
COPY --from=build --chown=quantaedge:quantaedge /app/.next/standalone ./
COPY --from=build --chown=quantaedge:quantaedge /app/public ./public
COPY --from=build --chown=quantaedge:quantaedge /app/.next/static ./.next/static
USER quantaedge
EXPOSE 3000
HEALTHCHECK --interval=15s --timeout=5s --start-period=20s --retries=5 \
  CMD node -e "fetch('http://127.0.0.1:3000/').then(r=>process.exit(r.status<500?0:1)).catch(()=>process.exit(1))"
CMD ["node","server.js"]
