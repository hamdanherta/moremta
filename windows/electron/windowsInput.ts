import { ChildProcessWithoutNullStreams, spawn } from 'node:child_process';

/**
 * Injektor mouse & keyboard Windows tanpa dependensi C++ native:
 * Menjalankan satu proses PowerShell persisten di background dengan P/Invoke user32.dll
 * agar latensi klik/drag/scroll/ketik < 10 ms.
 */
export class WindowsInputInjector {
  private proc: ChildProcessWithoutNullStreams | null = null;
  private initialized = false;

  private ensureProcess(): ChildProcessWithoutNullStreams | null {
    if (process.platform !== 'win32') return null;
    if (this.proc && !this.proc.killed) return this.proc;

    const child = spawn('powershell.exe', ['-NoLogo', '-NoProfile', '-NonInteractive', '-Command', '-'], {
      windowsHide: true,
      stdio: ['pipe', 'pipe', 'pipe'],
    });
    child.on('exit', () => {
      this.proc = null;
      this.initialized = false;
    });
    child.on('error', () => {
      this.proc = null;
      this.initialized = false;
    });

    const initScript = `
Add-Type -AssemblyName System.Windows.Forms
Add-Type @"
using System;
using System.Runtime.InteropServices;
public class MoremtaWin32 {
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
`;
    child.stdin.write(`${initScript}\n`);
    this.proc = child;
    this.initialized = true;
    return child;
  }

  private exec(cmd: string) {
    const p = this.ensureProcess();
    if (!p || !this.initialized) return;
    try {
      p.stdin.write(`${cmd}\n`);
    } catch {
      // ignore pipe errors
    }
  }

  performTap(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX));
    const ny = Math.min(1, Math.max(0, normY));
    this.exec(
      `$w=[MoremtaWin32]::GetSystemMetrics(0); $h=[MoremtaWin32]::GetSystemMetrics(1); [MoremtaWin32]::SetCursorPos([int]($w*${nx}), [int]($h*${ny})); [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTDOWN,0,0,0,[UIntPtr]::Zero); [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTUP,0,0,0,[UIntPtr]::Zero)`,
    );
  }

  performRightClick(normX: number, normY: number) {
    const nx = Math.min(1, Math.max(0, normX));
    const ny = Math.min(1, Math.max(0, normY));
    this.exec(
      `$w=[MoremtaWin32]::GetSystemMetrics(0); $h=[MoremtaWin32]::GetSystemMetrics(1); [MoremtaWin32]::SetCursorPos([int]($w*${nx}), [int]($h*${ny})); [MoremtaWin32]::mouse_event([MoremtaWin32]::RIGHTDOWN,0,0,0,[UIntPtr]::Zero); [MoremtaWin32]::mouse_event([MoremtaWin32]::RIGHTUP,0,0,0,[UIntPtr]::Zero)`,
    );
  }

  performDrag(x1: number, y1: number, x2: number, y2: number) {
    const nx1 = Math.min(1, Math.max(0, x1));
    const ny1 = Math.min(1, Math.max(0, y1));
    const nx2 = Math.min(1, Math.max(0, x2));
    const ny2 = Math.min(1, Math.max(0, y2));
    this.exec(
      `$w=[MoremtaWin32]::GetSystemMetrics(0); $h=[MoremtaWin32]::GetSystemMetrics(1); [MoremtaWin32]::SetCursorPos([int]($w*${nx1}), [int]($h*${ny1})); [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTDOWN,0,0,0,[UIntPtr]::Zero); Start-Sleep -Milliseconds 30; [MoremtaWin32]::SetCursorPos([int]($w*${nx2}), [int]($h*${ny2})); Start-Sleep -Milliseconds 30; [MoremtaWin32]::mouse_event([MoremtaWin32]::LEFTUP,0,0,0,[UIntPtr]::Zero)`,
    );
  }

  performScroll(normX: number, normY: number, deltaY: number) {
    const nx = Math.min(1, Math.max(0, normX));
    const ny = Math.min(1, Math.max(0, normY));
    const wheelDelta = deltaY >= 0 ? 240 : -240;
    this.exec(
      `$w=[MoremtaWin32]::GetSystemMetrics(0); $h=[MoremtaWin32]::GetSystemMetrics(1); [MoremtaWin32]::SetCursorPos([int]($w*${nx}), [int]($h*${ny})); [MoremtaWin32]::mouse_event([MoremtaWin32]::WHEEL,0,0,${wheelDelta},[UIntPtr]::Zero)`,
    );
  }

  performText(text: string) {
    // Escape SendKeys special chars (+^%~(){}[])
    const escaped = text.replace(/([+^%~(){}[\]])/g, '{$1}').replace(/'/g, "''");
    this.exec(`[System.Windows.Forms.SendKeys]::SendWait('${escaped}')`);
  }

  performSystemAction(action: string) {
    switch (action) {
      case 'back':
      case 'escape':
        this.exec(`[System.Windows.Forms.SendKeys]::SendWait('{ESC}')`);
        break;
      case 'home':
        this.exec(`[MoremtaWin32]::keybd_event(0x5B,0,0,[UIntPtr]::Zero); [MoremtaWin32]::keybd_event(0x5B,0,[MoremtaWin32]::KEYUP,[UIntPtr]::Zero)`);
        break;
      case 'enter':
        this.exec(`[System.Windows.Forms.SendKeys]::SendWait('{ENTER}')`);
        break;
      case 'backspace':
        this.exec(`[System.Windows.Forms.SendKeys]::SendWait('{BACKSPACE}')`);
        break;
      case 'volume_up':
        this.exec(`[MoremtaWin32]::keybd_event(0xAF,0,0,[UIntPtr]::Zero); [MoremtaWin32]::keybd_event(0xAF,0,[MoremtaWin32]::KEYUP,[UIntPtr]::Zero)`);
        break;
      case 'volume_down':
        this.exec(`[MoremtaWin32]::keybd_event(0xAE,0,0,[UIntPtr]::Zero); [MoremtaWin32]::keybd_event(0xAE,0,[MoremtaWin32]::KEYUP,[UIntPtr]::Zero)`);
        break;
      case 'volume_mute':
        this.exec(`[MoremtaWin32]::keybd_event(0xAD,0,0,[UIntPtr]::Zero); [MoremtaWin32]::keybd_event(0xAD,0,[MoremtaWin32]::KEYUP,[UIntPtr]::Zero)`);
        break;
      case 'lock_screen':
        this.exec(`rundll32.exe user32.dll,LockWorkStation`);
        break;
    }
  }

  destroy() {
    try {
      this.proc?.kill();
    } catch {
      // ignore
    }
    this.proc = null;
    this.initialized = false;
  }
}
