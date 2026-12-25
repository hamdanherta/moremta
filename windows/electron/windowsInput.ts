import { ChildProcessWithoutNullStreams, spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const WORKER_SCRIPT = `
Add-Type -AssemblyName System.Windows.Forms
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public class MoremtaWin32 {
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int X, int Y);
  [DllImport("user32.dll")] public static extern void mouse_event(uint dwFlags, int dx, int dy, int dwData, UIntPtr dwExtraInfo);
  [DllImport("user32.dll")] public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);
  [DllImport("user32.dll")] public static extern int GetSystemMetrics(int nIndex);
  public const uint LEFTDOWN = 0x0002;
  public const uint LEFTUP = 0x0004;
  public const uint RIGHTDOWN = 0x0008;
  public const uint RIGHTUP = 0x0010;
  public const uint WHEEL = 0x0800;
  public const uint KEYUP = 0x0002;
}
"@
[void][MoremtaWin32]::SetProcessDPIAware()
[Console]::Out.WriteLine("READY")
[Console]::Out.Flush()

while ($true) {
  $line = [Console]::In.ReadLine()
  if ($null -eq $line) { break }
  $parts = $line.Split(' ', 4)
  $cmd = $parts[0]
  try {
    $w = [MoremtaWin32]::GetSystemMetrics(0)
    $h = [MoremtaWin32]::GetSystemMetrics(1)
    switch ($cmd) {
      "MOVE" {
        $x = [int]([double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture) * $w)
        $y = [int]([double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture) * $h)
        [void][MoremtaWin32]::SetCursorPos($x, $y)
      }
      "DOWN" {
        $x = [int]([double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture) * $w)
        $y = [int]([double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture) * $h)
        [void][MoremtaWin32]::SetCursorPos($x, $y)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTDOWN, 0, 0, 0, [UIntPtr]::Zero)
      }
      "UP" {
        $x = [int]([double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture) * $w)
        $y = [int]([double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture) * $h)
        [void][MoremtaWin32]::SetCursorPos($x, $y)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTUP, 0, 0, 0, [UIntPtr]::Zero)
      }
      "TAP" {
        $x = [int]([double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture) * $w)
        $y = [int]([double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture) * $h)
        [void][MoremtaWin32]::SetCursorPos($x, $y)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTDOWN, 0, 0, 0, [UIntPtr]::Zero)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTUP, 0, 0, 0, [UIntPtr]::Zero)
      }
      "RCLICK" {
        $x = [int]([double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture) * $w)
        $y = [int]([double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture) * $h)
        [void][MoremtaWin32]::SetCursorPos($x, $y)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::RIGHTDOWN, 0, 0, 0, [UIntPtr]::Zero)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::RIGHTUP, 0, 0, 0, [UIntPtr]::Zero)
      }
      "SCROLL" {
        $x = [int]([double]::Parse($parts[1], [Globalization.CultureInfo]::InvariantCulture) * $w)
        $y = [int]([double]::Parse($parts[2], [Globalization.CultureInfo]::InvariantCulture) * $h)
        $d = [int]$parts[3]
        [void][MoremtaWin32]::SetCursorPos($x, $y)
        [MoremtaWin32]::mouse_event([MoremtaWin32]::WHEEL, 0, 0, $d, [UIntPtr]::Zero)
      }
      "TEXT" {
        $bytes = [Convert]::FromBase64String($parts[1])
        $txt = [Text.Encoding]::UTF8.GetString($bytes)
        $esc = [regex]::Replace($txt, '([+^%~(){}[\]])', '{$1}')
        [System.Windows.Forms.SendKeys]::SendWait($esc)
      }
      "KEY" {
        switch ($parts[1]) {
          "back" { [System.Windows.Forms.SendKeys]::SendWait('{ESC}') }
          "escape" { [System.Windows.Forms.SendKeys]::SendWait('{ESC}') }
          "enter" { [System.Windows.Forms.SendKeys]::SendWait('{ENTER}') }
          "backspace" { [System.Windows.Forms.SendKeys]::SendWait('{BACKSPACE}') }
          "home" {
            [MoremtaWin32]::keybd_event(0x5B, 0, 0, [UIntPtr]::Zero)
            [MoremtaWin32]::keybd_event(0x5B, 0, [MoremtaWin32]::KEYUP, [UIntPtr]::Zero)
          }
          "volume_up" {
            [MoremtaWin32]::keybd_event(0xAF, 0, 0, [UIntPtr]::Zero)
            [MoremtaWin32]::keybd_event(0xAF, 0, [MoremtaWin32]::KEYUP, [UIntPtr]::Zero)
          }
          "volume_down" {
            [MoremtaWin32]::keybd_event(0xAE, 0, 0, [UIntPtr]::Zero)
            [MoremtaWin32]::keybd_event(0xAE, 0, [MoremtaWin32]::KEYUP, [UIntPtr]::Zero)
          }
          "volume_mute" {
            [MoremtaWin32]::keybd_event(0xAD, 0, 0, [UIntPtr]::Zero)
            [MoremtaWin32]::keybd_event(0xAD, 0, [MoremtaWin32]::KEYUP, [UIntPtr]::Zero)
          }
          "lock_screen" { rundll32.exe user32.dll,LockWorkStation }
        }
      }
    }
  } catch {
    # ignore malformed command
  }
}
`;

/**
 * Injektor mouse & keyboard Windows berbasis script .ps1 DPI-aware (SetProcessDPIAware + user32.dll).
 * Mendukung MOVE real-time, DOWN/UP, TAP, RCLICK, SCROLL, TEXT, dan tombol sistem tanpa jeda.
 */
export class WindowsInputInjector {
  private proc: ChildProcessWithoutNullStreams | null = null;
  private scriptPath: string | null = null;
  private isReady = false;
  private readonly pendingQueue: string[] = [];

  private ensureProcess(): ChildProcessWithoutNullStreams | null {
    if (process.platform !== 'win32') return null;
    if (this.proc && !this.proc.killed) return this.proc;

    if (!this.scriptPath) {
      this.scriptPath = path.join(os.tmpdir(), 'moremta-input-worker.ps1');
      fs.writeFileSync(this.scriptPath, WORKER_SCRIPT, 'utf8');
    }

    const child = spawn(
      'powershell.exe',
      ['-NoLogo', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', this.scriptPath],
      {
        windowsHide: true,
        stdio: ['pipe', 'pipe', 'pipe'],
      },
    );

    child.stdout.on('data', (chunk: Buffer) => {
      if (!this.isReady && chunk.toString('utf8').includes('READY')) {
        this.isReady = true;
        while (this.pendingQueue.length > 0 && this.proc && !this.proc.killed) {
          const line = this.pendingQueue.shift()!;
          this.proc.stdin.write(`${line}\n`);
        }
      }
    });

    child.on('exit', () => {
      this.proc = null;
      this.isReady = false;
    });
    child.on('error', () => {
      this.proc = null;
      this.isReady = false;
    });

    this.proc = child;
    return child;
  }

  warmup() {
    this.ensureProcess();
  }

  private sendLine(line: string) {
    const p = this.ensureProcess();
    if (!p) return;
    if (!this.isReady) {
      this.pendingQueue.push(line);
      if (this.pendingQueue.length > 30) this.pendingQueue.shift();
      return;
    }
    try {
      p.stdin.write(`${line}\n`);
    } catch {
      // ignore
    }
  }

  performMove(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX)).toFixed(4);
    const ny = Math.min(1, Math.max(0, normY)).toFixed(4);
    this.sendLine(`MOVE ${nx} ${ny}`);
  }

  performDown(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX)).toFixed(4);
    const ny = Math.min(1, Math.max(0, normY)).toFixed(4);
    this.sendLine(`DOWN ${nx} ${ny}`);
  }

  performUp(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX)).toFixed(4);
    const ny = Math.min(1, Math.max(0, normY)).toFixed(4);
    this.sendLine(`UP ${nx} ${ny}`);
  }

  performTap(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX)).toFixed(4);
    const ny = Math.min(1, Math.max(0, normY)).toFixed(4);
    this.sendLine(`TAP ${nx} ${ny}`);
  }

  performRightClick(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX)).toFixed(4);
    const ny = Math.min(1, Math.max(0, normY)).toFixed(4);
    this.sendLine(`RCLICK ${nx} ${ny}`);
  }

  performDrag(x1: number, y1: number, x2: number, y2: number) {
    this.performDown(x1, y1);
    this.performUp(x2, y2);
  }

  performScroll(normX: number, normY: number, deltaY: number) {
    const nx = Math.min(1, Math.max(0, normX)).toFixed(4);
    const ny = Math.min(1, Math.max(0, normY)).toFixed(4);
    const wheelDelta = deltaY >= 0 ? 240 : -240;
    this.sendLine(`SCROLL ${nx} ${ny} ${wheelDelta}`);
  }

  performText(text: string) {
    const b64 = Buffer.from(text, 'utf8').toString('base64');
    this.sendLine(`TEXT ${b64}`);
  }

  performSystemAction(action: string) {
    this.sendLine(`KEY ${action}`);
  }

  destroy() {
    try {
      this.proc?.kill();
    } catch {
      // ignore
    }
    this.proc = null;
    this.isReady = false;
  }
}
