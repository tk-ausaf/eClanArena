/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_BRAND_NAME?: string;
  readonly VITE_SITE_HOST?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
