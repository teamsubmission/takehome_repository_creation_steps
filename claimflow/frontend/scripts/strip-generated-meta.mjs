// Remove generator bookkeeping files that add noise to diffs.
import { rmSync } from 'node:fs';
for (const f of ['.openapi-generator', '.openapi-generator-ignore', 'git_push.sh', 'README.md', '.gitignore']) {
  rmSync(new URL(`../src/app/api/generated/${f}`, import.meta.url), { recursive: true, force: true });
}
