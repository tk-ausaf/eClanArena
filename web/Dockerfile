# syntax=docker/dockerfile:1
# Stage 1: build the React app. Dependencies resolve ONLY through the internal artifact registry
# (see .npmrc). Pass it with: docker build --build-arg NPM_REGISTRY_URL=<internal npm registry URL> ./web
FROM node:20.18.1-alpine AS build
ARG NPM_REGISTRY_URL
ARG VITE_BRAND_NAME=eClanArena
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

# Stage 2: serve the static build with nginx.
# Both config files are templates: the image's entrypoint fills in the variables below at start and writes them
# to /etc/nginx/conf.d/. Only the listed variables are substituted, so nginx's own $variables are untouched.
#   API_UPSTREAM  host:port of the API (Compose: api:8080; Railway: <api service>.railway.internal:8080)
#   MEDIA_ORIGIN  origin images are loaded from, added to the CSP img-src (e.g. https://media.example.com)
FROM nginx:1.27.3-alpine
ENV API_UPSTREAM=api:8080 \
    MEDIA_ORIGIN= \
    NGINX_ENVSUBST_FILTER="API_UPSTREAM|MEDIA_ORIGIN"
RUN rm -f /etc/nginx/conf.d/default.conf
COPY nginx.conf /etc/nginx/templates/default.conf.template
COPY security-headers.conf /etc/nginx/templates/security-headers.inc.template
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
