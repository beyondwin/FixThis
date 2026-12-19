#!/usr/bin/env node
import { installRelease } from "./install-release.js";

if (process.env.FIXTHIS_NPM_SKIP_DOWNLOAD === "1") {
  console.log("[fixthis] skipped GitHub Release download because FIXTHIS_NPM_SKIP_DOWNLOAD=1");
  process.exit(0);
}

installRelease({ log: console.log }).catch((error) => {
  console.error(`[fixthis] postinstall failed: ${error.message}`);
  process.exit(1);
});
