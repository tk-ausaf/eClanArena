# syntax=docker/dockerfile:1
# Stage 1: build the React app. Dependencies resolve ONLY through the internal artifact registry
# (see .npmrc). Pass it with: docker build --build-arg NPM_REGISTRY_URL=<internal npm registry URL> ./web
FROM node:20.18.1-alpine AS build
ARG NPM_REGISTRY_URL
ARG VITE_BRAND_NAME=ClanArena
ARG VITE_SITE_HOST=
ENV NPM_REGISTRY_URL=${NPM_REGISTRY_URL} \
    VITE_BRAND_NAME=${VITE_BRAND_NAME} \
    VITE_SITE_HOST=${VITE_SITE_HOST}
WORKDIR /app
COPY package.json package-lock.json .npmrc ./
# Registry credentials, if needed, are mounted as a BuildKit secret and never stored in a layer:
#   docker build --secret id=npmrc,src=$HOME/.npmrc ...
RUN --mount=type=secret,id=npmrc,required=false \
    if [ -z "$NPM_REGISTRY_URL" ]; then echo "NPM_REGISTRY_URL build arg is required" >&2; exit 1; fi && \
    if [ -f /run/secrets/npmrc ]; then cp /run/secrets/npmrc /root/.npmrc; fi && \
    npm ci --no-audit --no-fund && \
    rm -f /root/.npmrc
COPY . .
RUN npm run build

# Stage 2: serve the static build with nginx
FROM nginx:1.27.3-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
