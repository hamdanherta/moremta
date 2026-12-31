import fs from 'node:fs';
import https from 'node:https';
import path from 'node:path';

export const GITHUB_REPO = 'hamdanherta/moremta';

export interface GitHubUpdateCheckResult {
  ok: boolean;
  currentVersion: string;
  latestVersion: string;
  hasUpdate: boolean;
  releaseName: string;
  releaseNotes: string;
  htmlUrl: string;
  downloadUrl: string | null;
  assetName: string | null;
  assetSize: number;
  error?: string;
}

export function compareSemver(a: string, b: string): number {
  const pa = a.replace(/^v/i, '').split('.').map((n) => parseInt(n, 10) || 0);
  const pb = b.replace(/^v/i, '').split('.').map((n) => parseInt(n, 10) || 0);
  for (let i = 0; i < 3; i++) {
    const diff = (pa[i] || 0) - (pb[i] || 0);
    if (diff !== 0) return diff;
  }
  return 0;
}

export function checkGitHubRelease(currentVersion: string): Promise<GitHubUpdateCheckResult> {
  return new Promise((resolve) => {
    const req = https.get(
      `https://api.github.com/repos/${GITHUB_REPO}/releases/latest`,
      {
        headers: {
          'User-Agent': `Moremta-Windows/${currentVersion}`,
          Accept: 'application/vnd.github+json',
        },
        timeout: 10000,
      },
      (res) => {
        let body = '';
        res.on('data', (chunk) => (body += chunk));
        res.on('end', () => {
          if (res.statusCode !== 200) {
            resolve({
              ok: false,
              currentVersion,
              latestVersion: currentVersion,
              hasUpdate: false,
              releaseName: '',
              releaseNotes: '',
              htmlUrl: `https://github.com/${GITHUB_REPO}/releases`,
              downloadUrl: null,
              assetName: null,
              assetSize: 0,
              error: res.statusCode === 404 ? 'Belum ada rilis GitHub yang dipublikasikan.' : `HTTP ${res.statusCode}`,
            });
            return;
          }
          try {
            const json = JSON.parse(body);
            const tag = String(json.tag_name || currentVersion).replace(/^v/i, '');
            const assets: Array<{ name: string; browser_download_url: string; size: number }> = Array.isArray(json.assets)
              ? json.assets
              : [];
            const exeAsset =
              assets.find((a) => a.name.toLowerCase().includes('setup') && a.name.toLowerCase().endsWith('.exe')) ||
              assets.find((a) => a.name.toLowerCase().endsWith('.exe')) ||
              null;
            resolve({
              ok: true,
              currentVersion,
              latestVersion: tag,
              hasUpdate: compareSemver(tag, currentVersion) > 0,
              releaseName: String(json.name || `v${tag}`),
              releaseNotes: String(json.body || '').slice(0, 600),
              htmlUrl: String(json.html_url || `https://github.com/${GITHUB_REPO}/releases`),
              downloadUrl: exeAsset?.browser_download_url || null,
              assetName: exeAsset?.name || null,
              assetSize: exeAsset?.size || 0,
            });
          } catch (e) {
            resolve({
              ok: false,
              currentVersion,
              latestVersion: currentVersion,
              hasUpdate: false,
              releaseName: '',
              releaseNotes: '',
              htmlUrl: `https://github.com/${GITHUB_REPO}/releases`,
              downloadUrl: null,
              assetName: null,
              assetSize: 0,
              error: e instanceof Error ? e.message : 'Gagal membaca respons GitHub.',
            });
          }
        });
      },
    );
    req.on('error', (err) => {
      resolve({
        ok: false,
        currentVersion,
        latestVersion: currentVersion,
        hasUpdate: false,
        releaseName: '',
        releaseNotes: '',
        htmlUrl: `https://github.com/${GITHUB_REPO}/releases`,
        downloadUrl: null,
        assetName: null,
        assetSize: 0,
        error: `Tidak ada koneksi internet atau GitHub tidak dapat dijangkau (${err.message}).`,
      });
    });
    req.on('timeout', () => {
      req.destroy();
    });
  });
}

export function downloadReleaseAsset(
  url: string,
  destDir: string,
  fileName: string,
  onProgress: (percent: number, downloadedBytes: number, totalBytes: number) => void,
): Promise<string> {
  return new Promise((resolve, reject) => {
    fs.mkdirSync(destDir, { recursive: true });
    const destPath = path.join(destDir, fileName);

    const fetchUrl = (targetUrl: string, redirectsLeft: number) => {
      https
        .get(
          targetUrl,
          { headers: { 'User-Agent': 'Moremta-Updater/1.1.0' } },
          (res) => {
            if (res.statusCode && res.statusCode >= 300 && res.statusCode < 400 && res.headers.location && redirectsLeft > 0) {
              fetchUrl(res.headers.location, redirectsLeft - 1);
              return;
            }
            if (res.statusCode !== 200) {
              reject(new Error(`Gagal unduh: HTTP ${res.statusCode}`));
              return;
            }
            const total = parseInt(res.headers['content-length'] || '0', 10) || 0;
            let received = 0;
            const file = fs.createWriteStream(destPath);
            res.on('data', (chunk: Buffer) => {
              received += chunk.length;
              const pct = total > 0 ? Math.min(100, Math.round((received / total) * 100)) : 0;
              onProgress(pct, received, total);
            });
            res.pipe(file);
            file.on('finish', () => {
              file.close(() => resolve(destPath));
            });
            file.on('error', (err) => reject(err));
          },
        )
        .on('error', reject);
    };

    fetchUrl(url, 5);
  });
}
