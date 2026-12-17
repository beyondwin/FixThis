import { readFileSync, readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const testFilePattern = /(?:-test|\.test)\.mjs$/;

/** Returns every Node test below scripts/, whether or not it is registered. */
export function nodeTestFiles(root = repoRoot) {
  return readdirSync(join(root, 'scripts'), { recursive: true })
    .map((name) => `scripts/${name.split('\\').join('/')}`)
    .filter((name) => testFilePattern.test(name))
    .sort();
}

// Conditions that hold on every pull request.
const alwaysTrue = new Set(['always()', '${{ always() }}']);

/** Returns the one-line commands of jobs and steps that run on every pull request. */
export function workflowCommands(workflow) {
  const jobs = workflow.slice(workflow.search(/^jobs:$/m)).split(/^(?= {2}[\w-]+:$)/m).slice(1);
  return jobs.flatMap((job) => {
    const steps = job.split(/^(?= {6}- )/m).slice(1);
    return runsAlways(job, 4) ? steps.filter((step) => runsAlways(step, 8)) : [];
  }).flatMap((step) => {
    const run = step.match(/^(?: {6}- | {8})run: (?!\|)(.+)$/m);
    return run ? [run[1].trim()] : [];
  });
}

function runsAlways(block, indent) {
  const condition = block.match(new RegExp(`^(?: {${indent}}| {${indent - 2}}- )if:(.*)$`, 'm'));
  return !condition || alwaysTrue.has(condition[1].trim());
}

/** Resolves npm scripts and console groups to the test files they execute. */
export function testFilesRunBy(commands, { npmScripts, consoleGroups }) {
  const files = new Set();
  const seen = new Set();
  const visit = (command) => {
    if (seen.has(command)) return;
    seen.add(command);
    for (const part of command.split('&&').map((text) => text.trim())) {
      const npm = part.match(/^npm run (?:-s )?([\w:-]+)/);
      if (npm) {
        if (!Object.hasOwn(npmScripts, npm[1])) throw new Error(`Unknown npm script: ${npm[1]}`);
        visit(npmScripts[npm[1]]);
        continue;
      }
      const groups = part.match(/^node scripts\/run-console-tests\.mjs (.+)$/);
      if (groups) {
        const names = groups[1].split(/\s+/);
        for (const name of names.includes('all') ? Object.keys(consoleGroups) : names) {
          for (const file of consoleGroups[name]) files.add(file);
        }
        continue;
      }
      if (part.startsWith('node --test ')) {
        for (const argument of part.split(/\s+/)) if (testFilePattern.test(argument)) files.add(argument);
      }
    }
  };
  for (const command of commands) visit(command);
  return files;
}

export function readCiTestCoverage(root = repoRoot) {
  const read = (path) => readFileSync(join(root, path), 'utf8');
  return testFilesRunBy(workflowCommands(read('.github/workflows/ci.yml')), {
    npmScripts: JSON.parse(read('package.json')).scripts,
    consoleGroups: JSON.parse(read('scripts/console-tests.json')),
  });
}
