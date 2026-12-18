#!/usr/bin/env node
// Writes the work-route table in the project map from the route registry.
// With --check, fails when the table is outdated or a route names a missing file.
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { CONNECTED_PROOF_COMMAND, ROUTES } from "./agent-route-registry.mjs";

const root = resolve(import.meta.dirname, "..");
const projectMapPath = resolve(root, "docs/guides/project-map.md");
const START = "<!-- routes:start -->\n";
const END = "<!-- routes:end -->";

function renderRouteTable(routes) {
  const code = (values) => values.map((value) => "`" + value + "`").join(", ");
  const rows = routes.map((route) => {
    const checks = code(route.focusedChecks) +
      (route.connectedProof ? "; on a device, `" + CONNECTED_PROOF_COMMAND + "`" : "");
    return `| ${route.title}<br>\`--task ${route.id}\` | ${code(route.docs)} | ${code(route.sources)} | ${route.boundary} | ${checks} |`;
  });
  return [
    "| Work | Read first | Start in | Boundary | Focused checks |",
    "| --- | --- | --- | --- | --- |",
    ...rows,
    "",
  ].join("\n");
}

export function withRouteTable(projectMap, routes = ROUTES) {
  const start = projectMap.indexOf(START);
  const end = projectMap.indexOf(END);
  if (start < 0 || end < start) throw new Error("The project map has no routes:start and routes:end markers");
  return projectMap.slice(0, start + START.length) + renderRouteTable(routes) + projectMap.slice(end);
}

export function routeTableProblems(projectMap, routes = ROUTES) {
  const problems = routes.flatMap((route) => [...route.docs, ...route.sources]
    .filter((path) => !existsSync(resolve(root, path)))
    .map((path) => route.id + " names a missing file: " + path));
  if (projectMap !== withRouteTable(projectMap, routes)) {
    problems.push("docs/guides/project-map.md is outdated. Run npm run docs:routes.");
  }
  return problems;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const projectMap = readFileSync(projectMapPath, "utf8");
  if (process.argv.includes("--check")) {
    const problems = routeTableProblems(projectMap);
    problems.forEach((problem) => console.error(problem));
    process.exitCode = problems.length ? 1 : 0;
  } else {
    writeFileSync(projectMapPath, withRouteTable(projectMap));
  }
}
