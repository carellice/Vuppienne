using System.Runtime.InteropServices;

namespace Vuppienne;

/// Win32 bits WinUI 3 lacks: a tray icon, and a file dialog (the WinRT picker fails in an elevated app).
static partial class Native
{
    public const int WM_LBUTTONUP = 0x0202, WM_RBUTTONUP = 0x0205, TrayMessage = 0x8001;

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    public struct NOTIFYICONDATA
    {
        public int cbSize; public IntPtr hWnd; public int uID; public int uFlags; public int uCallbackMessage; public IntPtr hIcon;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 128)] public string szTip;
        public int dwState, dwStateMask;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)] public string szInfo;
        public int uVersion;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 64)] public string szInfoTitle;
        public int dwInfoFlags; public Guid guidItem; public IntPtr hBalloonIcon;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    public struct OPENFILENAME
    {
        public int lStructSize; public IntPtr hwndOwner, hInstance; public string lpstrFilter; public IntPtr lpstrCustomFilter;
        public int nMaxCustFilter, nFilterIndex; public IntPtr lpstrFile; public int nMaxFile; public IntPtr lpstrFileTitle;
        public int nMaxFileTitle; public string? lpstrInitialDir, lpstrTitle; public int Flags; public short nFileOffset, nFileExtension;
        public string? lpstrDefExt; public IntPtr lCustData, lpfnHook; public string? lpTemplateName; public IntPtr pvReserved; public int dwReserved, FlagsEx;
    }

    public delegate IntPtr SubclassProc(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam, IntPtr id, IntPtr data);
    [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X, Y; }

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)] public static extern bool Shell_NotifyIcon(int message, ref NOTIFYICONDATA data);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern IntPtr LoadImage(IntPtr hInst, string name, int type, int cx, int cy, int load);
    [DllImport("comctl32.dll")] public static extern bool SetWindowSubclass(IntPtr hWnd, SubclassProc proc, IntPtr id, IntPtr data);
    [DllImport("comctl32.dll")] public static extern IntPtr DefSubclassProc(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam);
    [DllImport("user32.dll")] public static extern IntPtr CreatePopupMenu();
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern bool AppendMenu(IntPtr menu, int flags, IntPtr id, string? text);
    [DllImport("user32.dll")] public static extern int TrackPopupMenu(IntPtr menu, int flags, int x, int y, int reserved, IntPtr hWnd, IntPtr rect);
    [DllImport("user32.dll")] public static extern bool DestroyMenu(IntPtr menu);
    [DllImport("user32.dll")] public static extern bool GetCursorPos(out POINT p);
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")] public static extern int GetDpiForWindow(IntPtr hWnd);
    [DllImport("comdlg32.dll", CharSet = CharSet.Unicode)] public static extern bool GetOpenFileName(ref OPENFILENAME ofn);

    public static string? OpenFile(IntPtr owner, string filter)
    {
        var buffer = Marshal.AllocHGlobal(2048);
        try
        {
            Marshal.WriteInt16(buffer, 0);
            var ofn = new OPENFILENAME
            {
                lStructSize = Marshal.SizeOf<OPENFILENAME>(), hwndOwner = owner, lpstrFilter = filter,
                lpstrFile = buffer, nMaxFile = 1024, Flags = 0x00001000 | 0x00000800, // FILEMUSTEXIST | PATHMUSTEXIST
            };
            return GetOpenFileName(ref ofn) ? Marshal.PtrToStringUni(buffer) : null;
        }
        finally { Marshal.FreeHGlobal(buffer); }
    }
}

sealed class Tray : IDisposable
{
    Native.NOTIFYICONDATA data;
    readonly Native.SubclassProc proc; // kept in a field so the GC does not collect the callback
    public event Action? Open, Toggle, Exit;
    public string ToggleLabel { get; set; } = "Accendi";

    public Tray(IntPtr hWnd, string iconPath)
    {
        var icon = Native.LoadImage(IntPtr.Zero, iconPath, 1, 0, 0, 0x10 | 0x40); // IMAGE_ICON, LOADFROMFILE | DEFAULTSIZE
        data = new Native.NOTIFYICONDATA
        {
            cbSize = Marshal.SizeOf<Native.NOTIFYICONDATA>(), hWnd = hWnd, uID = 1, uFlags = 1 | 2 | 4,
            uCallbackMessage = Native.TrayMessage, hIcon = icon, hBalloonIcon = icon, szTip = "Vuppienne", szInfo = "", szInfoTitle = "",
        };
        Native.Shell_NotifyIcon(0, ref data);
        proc = WndProc;
        Native.SetWindowSubclass(hWnd, proc, 1, IntPtr.Zero);
    }

    public void Update(string tip, string? notice)
    {
        data.szTip = tip.Length > 127 ? tip[..127] : tip;
        data.uFlags = 1 | 2 | 4 | (notice is null ? 0 : 0x10);
        data.szInfoTitle = notice is null ? "" : tip;
        data.szInfo = notice ?? "";
        data.dwInfoFlags = 4 | 0x20; // NIIF_USER | NIIF_LARGE_ICON
        Native.Shell_NotifyIcon(1, ref data);
    }

    IntPtr WndProc(IntPtr hWnd, uint msg, IntPtr wParam, IntPtr lParam, IntPtr id, IntPtr refData)
    {
        if (msg == Native.TrayMessage)
        {
            var mouse = (int)lParam & 0xFFFF;
            if (mouse == Native.WM_LBUTTONUP) Open?.Invoke();
            else if (mouse == Native.WM_RBUTTONUP) ShowMenu(hWnd);
            return IntPtr.Zero;
        }
        return Native.DefSubclassProc(hWnd, msg, wParam, lParam);
    }

    void ShowMenu(IntPtr hWnd)
    {
        var menu = Native.CreatePopupMenu();
        Native.AppendMenu(menu, 0, 1, "Apri Vuppienne");
        Native.AppendMenu(menu, 0, 2, ToggleLabel);
        Native.AppendMenu(menu, 0x800, 0, null); // separator
        Native.AppendMenu(menu, 0, 3, "Esci");
        Native.GetCursorPos(out var p);
        Native.SetForegroundWindow(hWnd);
        var choice = Native.TrackPopupMenu(menu, 0x100 | 0x20, p.X, p.Y, 0, hWnd, IntPtr.Zero); // RETURNCMD | BOTTOMALIGN
        Native.DestroyMenu(menu);
        (choice switch { 1 => Open, 2 => Toggle, 3 => Exit, _ => null })?.Invoke();
    }

    public void Dispose() => Native.Shell_NotifyIcon(2, ref data);
}
