using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using DragDropEffects = System.Windows.DragDropEffects;
using IDataObject = System.Windows.IDataObject;
using DataFormats = System.Windows.DataFormats;

namespace StreamDockWinUI.Services
{
    public sealed record DroppedAppItem(
        string DisplayName,
        string LaunchTarget,
        string ActionType,
        BitmapSource? Icon
    );

    /// <summary>
    /// Resuelve elementos arrastrados desde el Explorador, Escritorio y Menú Inicio de Windows 10/11
    /// (incluyendo apps clásicas .exe/.lnk y apps modernas UWP/MSIX entregadas vía "Shell IDList Array"
    /// con efecto permitido Link y destino shell:AppsFolder\AUMID).
    /// </summary>
    public static class ShellDropHelper
    {
        public const string ShellIdListArrayFormat = "Shell IDList Array";
        private const string UniformResourceLocatorWFormat = "UniformResourceLocatorW";

        private static readonly Guid IID_IShellItem2 = new("7E9FB0D3-919F-4307-AB2E-9B1860310C93");
        private static readonly Guid IID_IShellItemImageFactory = new("BCC18B79-BA16-442F-80C4-8A59C30C463B");

        // PKEY_AppUserModel_ID = {9F4C2855-9F79-4B39-A8D0-E1D42DE1D5F3}, 5
        private static PROPERTYKEY PKEY_AppUserModel_ID = new()
        {
            fmtid = new Guid("9F4C2855-9F79-4B39-A8D0-E1D42DE1D5F3"),
            pid = 5
        };

        private enum SIGDN : uint
        {
            NORMALDISPLAY = 0x00000000,
            PARENTRELATIVEPARSING = 0x80018001,
            DESKTOPABSOLUTEPARSING = 0x80028000,
            FILESYSPATH = 0x80058000
        }

        [Flags]
        private enum SIIGBF : uint
        {
            RESIZETOFIT = 0x00000000,
            BIGGERSIZEOK = 0x00000001,
            ICONONLY = 0x00000004
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct SIZE
        {
            public int cx;
            public int cy;
            public SIZE(int width, int height)
            {
                cx = width;
                cy = height;
            }
        }

        [StructLayout(LayoutKind.Sequential, Pack = 4)]
        private struct PROPERTYKEY
        {
            public Guid fmtid;
            public uint pid;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct BITMAP
        {
            public int bmType;
            public int bmWidth;
            public int bmHeight;
            public int bmWidthBytes;
            public ushort bmPlanes;
            public ushort bmBitsPixel;
            public IntPtr bmBits;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct BITMAPINFOHEADER
        {
            public uint biSize;
            public int biWidth;
            public int biHeight;
            public ushort biPlanes;
            public ushort biBitCount;
            public uint biCompression;
            public uint biSizeImage;
            public int biXPelsPerMeter;
            public int biYPelsPerMeter;
            public uint biClrUsed;
            public uint biClrImportant;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct BITMAPINFO
        {
            public BITMAPINFOHEADER bmiHeader;
            public uint bmiColors;
        }

        [ComImport]
        [Guid("7E9FB0D3-919F-4307-AB2E-9B1860310C93")]
        [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        private interface IShellItem2
        {
            // IShellItem methods (slots 3..7)
            [PreserveSig] int BindToHandler(IntPtr pbc, [MarshalAs(UnmanagedType.LPStruct)] Guid bhid, [MarshalAs(UnmanagedType.LPStruct)] Guid riid, out IntPtr ppv);
            [PreserveSig] int GetParent(out IntPtr ppsi);
            [PreserveSig] int GetDisplayName(SIGDN sigdnName, [MarshalAs(UnmanagedType.LPWStr)] out string? ppszName);
            [PreserveSig] int GetAttributes(uint sfgaoMask, out uint psfgaoAttribs);
            [PreserveSig] int Compare(IntPtr psi, uint hint, out int piOrder);

            // IShellItem2 methods (slots 8..17)
            [PreserveSig] int GetPropertyStore(int flags, ref Guid riid, out IntPtr ppv);
            [PreserveSig] int GetPropertyStoreWithCreateObject(int flags, [MarshalAs(UnmanagedType.IUnknown)] object punkCreateObject, ref Guid riid, out IntPtr ppv);
            [PreserveSig] int GetPropertyStoreForKeys(IntPtr rgKeys, uint cKeys, int flags, ref Guid riid, out IntPtr ppv);
            [PreserveSig] int GetPropertyDescriptionList(ref PROPERTYKEY keyType, ref Guid riid, out IntPtr ppv);
            [PreserveSig] int Update(IntPtr pbc);
            [PreserveSig] int GetProperty(ref PROPERTYKEY key, out IntPtr ppropvar);
            [PreserveSig] int GetCLSID(ref PROPERTYKEY key, out Guid pclsid);
            [PreserveSig] int GetFileTime(ref PROPERTYKEY key, out long pft);
            [PreserveSig] int GetInt32(ref PROPERTYKEY key, out int pi);
            [PreserveSig] int GetString(ref PROPERTYKEY key, [MarshalAs(UnmanagedType.LPWStr)] out string? ppsz);
        }

        [ComImport]
        [Guid("BCC18B79-BA16-442F-80C4-8A59C30C463B")]
        [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        private interface IShellItemImageFactory
        {
            [PreserveSig]
            int GetImage(SIZE size, SIIGBF flags, out IntPtr phbm);
        }

        [DllImport("shell32.dll")]
        private static extern IntPtr ILCombine(IntPtr pidl1, IntPtr pidl2);

        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        private static extern int SHCreateItemFromIDList(
            IntPtr pidl,
            ref Guid riid,
            [MarshalAs(UnmanagedType.Interface)] out IShellItem2? ppv);

        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        private static extern int SHCreateItemFromParsingName(
            [MarshalAs(UnmanagedType.LPWStr)] string pszPath,
            IntPtr pbc,
            ref Guid riid,
            [MarshalAs(UnmanagedType.Interface)] out IShellItem2? ppv);

        [DllImport("ole32.dll")]
        private static extern void CoTaskMemFree(IntPtr pv);

        [DllImport("gdi32.dll", SetLastError = true)]
        private static extern bool DeleteObject(IntPtr hObject);

        [DllImport("gdi32.dll", SetLastError = true)]
        private static extern int GetObject(IntPtr hObject, int nCount, out BITMAP lpObject);

        [DllImport("gdi32.dll", SetLastError = true)]
        private static extern int GetDIBits(
            IntPtr hdc,
            IntPtr hbmp,
            uint uStartScan,
            uint cScanLines,
            [Out] byte[] lpvBits,
            ref BITMAPINFO lpbi,
            uint uUsage);

        [DllImport("user32.dll")]
        private static extern IntPtr GetDC(IntPtr hWnd);

        [DllImport("user32.dll")]
        private static extern int ReleaseDC(IntPtr hWnd, IntPtr hDC);

        /// <summary>
        /// Verifica si el objeto arrastrado contiene un archivo, un elemento del Menú Inicio
        /// (Shell IDList Array) o un enlace web.
        /// </summary>
        public static bool CanExtractDroppedItem(IDataObject data)
        {
            try
            {
                return data.GetDataPresent(DataFormats.FileDrop) ||
                       data.GetDataPresent(ShellIdListArrayFormat) ||
                       data.GetDataPresent(UniformResourceLocatorWFormat);
            }
            catch
            {
                return false;
            }
        }

        /// <summary>
        /// Elige un DragDropEffects compatible con AllowedEffects del origen.
        /// El Menú Inicio de Windows 10/11 normalmente solo permite DragDropEffects.Link:
        /// si devolvemos Copy sin validar AllowedEffects, Windows bloquea el drop.
        /// </summary>
        public static DragDropEffects ChooseAllowedDropEffect(DragDropEffects allowedEffects)
        {
            if (allowedEffects.HasFlag(DragDropEffects.Copy)) return DragDropEffects.Copy;
            if (allowedEffects.HasFlag(DragDropEffects.Link)) return DragDropEffects.Link;
            if (allowedEffects.HasFlag(DragDropEffects.Move)) return DragDropEffects.Move;
            return DragDropEffects.None;
        }

        /// <summary>
        /// Determina si una cadena parece un AppUserModelID (AUMID) o ruta virtual de AppsFolder
        /// (p.ej. "Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft" o "{GUID}\app.exe") que debe
        /// prefijarse con "shell:AppsFolder\".
        /// </summary>
        public static bool LooksLikeBareAumid(string? value)
        {
            if (string.IsNullOrWhiteSpace(value)) return false;
            var v = value.Trim().Trim('"');
            if (v.StartsWith("shell:", StringComparison.OrdinalIgnoreCase)) return false;
            if (File.Exists(v) || Directory.Exists(v)) return false;
            // UWP/MSIX PackageFamilyName!AppId o KnownFolder GUID relativo de AppsFolder
            return v.Contains('!') ||
                   (v.StartsWith("{", StringComparison.Ordinal) && v.Contains("}\\", StringComparison.Ordinal));
        }

        public static string NormalizeShellLaunchTarget(string rawTarget)
        {
            var trimmed = rawTarget.Trim().Trim('"');
            if (LooksLikeBareAumid(trimmed))
            {
                return $"shell:AppsFolder\\{trimmed}";
            }
            return trimmed;
        }

        /// <summary>
        /// Extrae nombre, destino ejecutable (ruta real o shell:AppsFolder\AUMID) e icono 256x256
        /// de un programa o archivo soltado desde Explorador, Escritorio o Menú Inicio.
        /// </summary>
        public static DroppedAppItem? TryExtractDroppedItem(IDataObject data)
        {
            string? nonFileDropCandidate = null;

            // 1. Archivo real en disco (CF_HDROP): .exe, .lnk, .url, .bat, carpetas...
            // Nota: Windows 11 Start Menu puede poner un AUMID crudo (p.ej. "Microsoft..._8wekyb3d8bbwe!Minecraft")
            // dentro de FileDrop aunque NO sea un archivo en disco. Si no existe en disco, dejamos que
            // "Shell IDList Array" lo resuelva con nombre amigable e icono 256x256, y guardamos el candidato.
            try
            {
                if (data.GetDataPresent(DataFormats.FileDrop) &&
                    data.GetData(DataFormats.FileDrop) is string[] files &&
                    files.Length > 0 &&
                    !string.IsNullOrWhiteSpace(files[0]))
                {
                    var filePath = files[0].Trim().Trim('"');
                    if (File.Exists(filePath) || Directory.Exists(filePath))
                    {
                        var displayName = Directory.Exists(filePath)
                            ? Path.GetFileName(filePath.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar))
                            : Path.GetFileNameWithoutExtension(filePath);
                        if (string.IsNullOrWhiteSpace(displayName))
                            displayName = filePath;

                        var icon = IconExtractor.ExtractBitmapFromFile(filePath)
                                ?? ExtractIconFromShellParsingName(filePath);
                        return new DroppedAppItem(displayName, filePath, "LAUNCH_APP", icon);
                    }

                    nonFileDropCandidate = filePath;
                }
            }
            catch
            {
            }

            // 2. Shell IDList Array (Menú Inicio de Windows 10/11, Todas las apps, shell:AppsFolder, UWP/MSIX)
            try
            {
                if (data.GetDataPresent(ShellIdListArrayFormat))
                {
                    var raw = data.GetData(ShellIdListArrayFormat);
                    byte[]? bytes = raw switch
                    {
                        MemoryStream ms => ms.ToArray(),
                        byte[] arr => arr,
                        Stream st => ReadAllBytes(st),
                        _ => null
                    };

                    if (bytes != null && bytes.Length >= 12)
                    {
                        var fromShell = TryResolveFromCida(bytes);
                        if (fromShell != null) return fromShell;
                    }
                }
            }
            catch
            {
            }

            // 2b. Si FileDrop trajo un AUMID crudo o ruta virtual sin Shell IDList Array válido,
            // resolverlo directamente contra shell:AppsFolder\<AUMID> para obtener nombre real e icono.
            if (!string.IsNullOrWhiteSpace(nonFileDropCandidate))
            {
                var shellTarget = NormalizeShellLaunchTarget(nonFileDropCandidate);
                var resolved = TryResolveFromParsingName(shellTarget);
                if (resolved != null) return resolved;

                var fallbackName = nonFileDropCandidate.Contains('!')
                    ? nonFileDropCandidate.Substring(nonFileDropCandidate.LastIndexOf('!') + 1)
                    : Path.GetFileNameWithoutExtension(nonFileDropCandidate);
                if (string.IsNullOrWhiteSpace(fallbackName))
                    fallbackName = nonFileDropCandidate;

                var fallbackIcon = ExtractIconFromShellParsingName(shellTarget);
                return new DroppedAppItem(fallbackName, shellTarget, "LAUNCH_APP", fallbackIcon);
            }

            // 3. URL arrastrada desde el navegador
            try
            {
                if (data.GetDataPresent(UniformResourceLocatorWFormat))
                {
                    var url = data.GetData(UniformResourceLocatorWFormat) as string;
                    if (string.IsNullOrWhiteSpace(url) && data.GetData(UniformResourceLocatorWFormat) is MemoryStream ums)
                    {
                        url = System.Text.Encoding.Unicode.GetString(ums.ToArray()).TrimEnd('\0');
                    }
                    if (!string.IsNullOrWhiteSpace(url) &&
                        (url.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                         url.StartsWith("https://", StringComparison.OrdinalIgnoreCase)))
                    {
                        var cleanUrl = url.Trim();
                        var hostName = Uri.TryCreate(cleanUrl, UriKind.Absolute, out var uri)
                            ? uri.Host.Replace("www.", "", StringComparison.OrdinalIgnoreCase)
                            : "Web";
                        return new DroppedAppItem(hostName, cleanUrl, "OPEN_URL", null);
                    }
                }
            }
            catch
            {
            }

            return null;
        }

        private static DroppedAppItem? TryResolveFromParsingName(string parsingName)
        {
            if (string.IsNullOrWhiteSpace(parsingName)) return null;
            IShellItem2? shellItem = null;
            try
            {
                Guid iid = IID_IShellItem2;
                int hr = SHCreateItemFromParsingName(parsingName.Trim().Trim('"'), IntPtr.Zero, ref iid, out shellItem);
                if (hr != 0 || shellItem == null) return null;

                shellItem.GetDisplayName(SIGDN.NORMALDISPLAY, out string? displayName);
                BitmapSource? icon = ExtractIconFromImageFactory(shellItem as IShellItemImageFactory);

                var normalizedTarget = NormalizeShellLaunchTarget(parsingName);
                var name = !string.IsNullOrWhiteSpace(displayName)
                    ? displayName.Trim()
                    : normalizedTarget;
                return new DroppedAppItem(name, normalizedTarget, "LAUNCH_APP", icon);
            }
            catch
            {
                return null;
            }
            finally
            {
                if (shellItem != null)
                {
                    try { Marshal.ReleaseComObject(shellItem); } catch { }
                }
            }
        }

        private static DroppedAppItem? TryResolveFromCida(byte[] cidaBytes)
        {
            uint cidl = BitConverter.ToUInt32(cidaBytes, 0);
            if (cidl < 1) return null;

            uint parentOffset = BitConverter.ToUInt32(cidaBytes, 4);
            uint firstChildOffset = BitConverter.ToUInt32(cidaBytes, 8);
            if (parentOffset >= cidaBytes.Length || firstChildOffset >= cidaBytes.Length)
                return null;

            GCHandle handle = GCHandle.Alloc(cidaBytes, GCHandleType.Pinned);
            IntPtr fullPidl = IntPtr.Zero;
            IShellItem2? shellItem = null;
            try
            {
                IntPtr basePtr = handle.AddrOfPinnedObject();
                IntPtr parentPidl = IntPtr.Add(basePtr, (int)parentOffset);
                IntPtr childPidl = IntPtr.Add(basePtr, (int)firstChildOffset);

                fullPidl = ILCombine(parentPidl, childPidl);
                if (fullPidl == IntPtr.Zero) return null;

                Guid iid = IID_IShellItem2;
                int hr = SHCreateItemFromIDList(fullPidl, ref iid, out shellItem);
                if (hr != 0 || shellItem == null) return null;

                shellItem.GetDisplayName(SIGDN.NORMALDISPLAY, out string? displayName);
                BitmapSource? icon = ExtractIconFromImageFactory(shellItem as IShellItemImageFactory);

                // A) ¿Tiene ruta real existente en disco (.lnk, .exe, carpeta)?
                if (shellItem.GetDisplayName(SIGDN.FILESYSPATH, out string? fsPath) == 0 &&
                    !string.IsNullOrWhiteSpace(fsPath) &&
                    (File.Exists(fsPath) || Directory.Exists(fsPath)))
                {
                    var name = !string.IsNullOrWhiteSpace(displayName)
                        ? displayName.Trim()
                        : Path.GetFileNameWithoutExtension(fsPath);
                    icon ??= IconExtractor.ExtractBitmapFromFile(fsPath);
                    return new DroppedAppItem(name, fsPath, "LAUNCH_APP", icon);
                }

                // B) App moderna UWP / MSIX / Microsoft Store (AppUserModelID -> shell:AppsFolder\AUMID)
                string? aumid = null;
                if (shellItem.GetString(ref PKEY_AppUserModel_ID, out string? propAumid) == 0 &&
                    !string.IsNullOrWhiteSpace(propAumid))
                {
                    aumid = propAumid.Trim();
                }

                if (string.IsNullOrWhiteSpace(aumid) &&
                    shellItem.GetDisplayName(SIGDN.PARENTRELATIVEPARSING, out string? relParsing) == 0 &&
                    !string.IsNullOrWhiteSpace(relParsing))
                {
                    var trimmedRel = relParsing.Trim();
                    // En AppsFolder, PARENTRELATIVEPARSING devuelve el AUMID directamente
                    if (trimmedRel.Contains('!') || trimmedRel.Contains('\\') || trimmedRel.Contains('_'))
                    {
                        aumid = trimmedRel;
                    }
                }

                if (!string.IsNullOrWhiteSpace(aumid))
                {
                    var target = aumid.StartsWith("shell:", StringComparison.OrdinalIgnoreCase)
                        ? aumid
                        : $"shell:AppsFolder\\{aumid}";
                    var name = !string.IsNullOrWhiteSpace(displayName) ? displayName.Trim() : aumid;
                    icon ??= ExtractIconFromShellParsingName(target);
                    return new DroppedAppItem(name, target, "LAUNCH_APP", icon);
                }

                // C) Fallback con ruta de parseo absoluta normalizada
                if (shellItem.GetDisplayName(SIGDN.DESKTOPABSOLUTEPARSING, out string? absParsing) == 0 &&
                    !string.IsNullOrWhiteSpace(absParsing))
                {
                    var normalizedAbs = NormalizeShellLaunchTarget(absParsing);
                    var name = !string.IsNullOrWhiteSpace(displayName) ? displayName.Trim() : normalizedAbs;
                    icon ??= ExtractIconFromShellParsingName(normalizedAbs);
                    return new DroppedAppItem(name, normalizedAbs, "LAUNCH_APP", icon);
                }
            }
            finally
            {
                if (shellItem != null)
                {
                    try { Marshal.ReleaseComObject(shellItem); } catch { }
                }
                if (fullPidl != IntPtr.Zero)
                {
                    CoTaskMemFree(fullPidl);
                }
                if (handle.IsAllocated)
                {
                    handle.Free();
                }
            }

            return null;
        }

        /// <summary>
        /// Extrae un icono 256x256 con transparencia alfa real desde cualquier ruta de Shell
        /// (incluyendo shell:AppsFolder\... para apps UWP/MSIX y accesos directos .lnk).
        /// </summary>
        public static BitmapSource? ExtractIconFromShellParsingName(string parsingName)
        {
            if (string.IsNullOrWhiteSpace(parsingName)) return null;

            IShellItem2? shellItem = null;
            try
            {
                Guid iid = IID_IShellItem2;
                int hr = SHCreateItemFromParsingName(NormalizeShellLaunchTarget(parsingName), IntPtr.Zero, ref iid, out shellItem);
                if (hr != 0 || shellItem == null) return null;
                return ExtractIconFromImageFactory(shellItem as IShellItemImageFactory);
            }
            catch
            {
                return null;
            }
            finally
            {
                if (shellItem != null)
                {
                    try { Marshal.ReleaseComObject(shellItem); } catch { }
                }
            }
        }

        private static BitmapSource? ExtractIconFromImageFactory(IShellItemImageFactory? factory)
        {
            if (factory == null) return null;

            IntPtr hBitmap = IntPtr.Zero;
            try
            {
                var size = new SIZE(256, 256);
                int hr = factory.GetImage(size, SIIGBF.ICONONLY | SIIGBF.BIGGERSIZEOK, out hBitmap);
                if (hr != 0 || hBitmap == IntPtr.Zero)
                {
                    // Algunas apps MSIX/Store renderizan su logo solo sin ICONONLY
                    hr = factory.GetImage(size, SIIGBF.BIGGERSIZEOK, out hBitmap);
                }
                if (hr != 0 || hBitmap == IntPtr.Zero) return null;

                var bmp = ConvertHBitmapToBgra32(hBitmap);
                return bmp != null ? IconExtractor.TrimTransparentBounds(bmp) : null;
            }
            catch
            {
                return null;
            }
            finally
            {
                if (hBitmap != IntPtr.Zero)
                {
                    DeleteObject(hBitmap);
                }
            }
        }

        private static BitmapSource? ConvertHBitmapToBgra32(IntPtr hBitmap)
        {
            if (GetObject(hBitmap, Marshal.SizeOf<BITMAP>(), out BITMAP bm) == 0)
                return null;

            int width = bm.bmWidth;
            int height = Math.Abs(bm.bmHeight);
            if (width <= 0 || height <= 0 || width > 1024 || height > 1024)
                return null;

            int stride = width * 4;
            byte[] pixels = new byte[stride * height];

            var bmi = new BITMAPINFO
            {
                bmiHeader = new BITMAPINFOHEADER
                {
                    biSize = (uint)Marshal.SizeOf<BITMAPINFOHEADER>(),
                    biWidth = width,
                    biHeight = -height, // top-down
                    biPlanes = 1,
                    biBitCount = 32,
                    biCompression = 0 // BI_RGB
                }
            };

            IntPtr hdc = GetDC(IntPtr.Zero);
            try
            {
                int lines = GetDIBits(hdc, hBitmap, 0, (uint)height, pixels, ref bmi, 0);
                if (lines == 0) return null;
            }
            finally
            {
                if (hdc != IntPtr.Zero) ReleaseDC(IntPtr.Zero, hdc);
            }

            bool hasAnyAlpha = false;
            bool isStraightAlpha = false;
            for (int i = 0; i < pixels.Length; i += 4)
            {
                byte b = pixels[i];
                byte g = pixels[i + 1];
                byte r = pixels[i + 2];
                byte a = pixels[i + 3];
                if (a != 0)
                {
                    hasAnyAlpha = true;
                    if (r > a || g > a || b > a)
                    {
                        isStraightAlpha = true;
                    }
                }
            }

            if (!hasAnyAlpha)
            {
                for (int i = 3; i < pixels.Length; i += 4)
                {
                    pixels[i] = 255;
                }
                isStraightAlpha = true;
            }

            var format = isStraightAlpha ? PixelFormats.Bgra32 : PixelFormats.Pbgra32;
            var bitmap = BitmapSource.Create(width, height, 96, 96, format, null, pixels, stride);
            bitmap.Freeze();
            return bitmap;
        }

        private static byte[] ReadAllBytes(Stream stream)
        {
            if (stream.CanSeek) stream.Position = 0;
            using var copy = new MemoryStream();
            stream.CopyTo(copy);
            return copy.ToArray();
        }
    }
}
