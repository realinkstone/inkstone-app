// Boundless web setup: the engine. Everything that finds, downloads, checks and installs Boundless lives here; the window
// (Ui.cs) and the command line (Program.cs) only drive it and show what it reports. Port of the tested PowerShell installer.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Management;
using System.Net;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Xml.Linq;
using Microsoft.Win32;

namespace Boundless.Setup
{
    internal enum StageState { Pending, Active, Done, Error }

    internal enum StatusKind { Text, Ok, Error }

    internal enum Relation { Fresh, Update, Same, Newer }

    internal static class Const
    {
        // The repo as GitHub names it now. It was BoundlessReader/Boundless until 2026-11-12; GitHub answers to the old name too, but the
        // addresses it sends for the files carry the new one.
        public const string Repo = "BoundlessReader/BoundlessReader";
        public const string OldRepo = "BoundlessReader/Boundless";
        public const string Discord = "https://discord.gg/BDbk4AYV72";
        public static readonly string Version = ReadVersion();

        private static string ReadVersion()
        {
            try
            {
                var a = (AssemblyInformationalVersionAttribute)Attribute.GetCustomAttribute(Assembly.GetExecutingAssembly(), typeof(AssemblyInformationalVersionAttribute));
                if (a != null) return a.InformationalVersion;
            }
            catch { }
            return "3.4.0";
        }
    }

    internal sealed class Options
    {
        public bool Silent, Demo, DemoFail, Check, Reinstall, Uninstall, NoLaunch, Auto, NoApi, VcForce, VcDryRun, Help, NoMotion, VerifyOnly;
        public string DemoScenario = "update";
        public double DemoSpeed = 1.0;
        public string Dir, Msi, LogPath, Fit, Proxy;
        public List<string> Unknown = new List<string>();

        public static Options Parse(string[] args)
        {
            var o = new Options();
            for (int i = 0; i < args.Length; i++)
            {
                string raw = args[i];
                string a = raw.ToLowerInvariant();
                string val = null;
                int eq = raw.IndexOf('=');
                if (eq > 0 && raw.StartsWith("--", StringComparison.Ordinal)) { val = raw.Substring(eq + 1); a = raw.Substring(0, eq).ToLowerInvariant(); }
                Func<string> next = () => val ?? (i + 1 < args.Length ? args[++i] : null);
                switch (a)
                {
                    case "/s": case "-s": case "--silent": case "/silent": o.Silent = true; break;
                    case "--demo": o.Demo = true; break;
                    case "--demo-fresh": o.Demo = true; o.DemoScenario = "fresh"; break;
                    case "--demo-same": o.Demo = true; o.DemoScenario = "same"; break;
                    case "--demo-fail": o.Demo = true; o.DemoFail = true; break;
                    case "--demo-speed":
                        double sp;
                        if (double.TryParse(next(), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out sp) && sp > 0.01) o.DemoSpeed = sp;
                        break;
                    case "--check": o.Check = true; break;
                    case "--reinstall": o.Reinstall = true; break;
                    case "--uninstall": o.Uninstall = true; break;
                    case "--no-launch": o.NoLaunch = true; break;
                    case "--auto": o.Auto = true; break;
                    case "--no-api": o.NoApi = true; break;
                    case "--no-motion": o.NoMotion = true; break;
                    case "--verify-only": o.VerifyOnly = true; break;
                    case "--proxy": o.Proxy = next(); break;
                    case "--vc-force": o.VcForce = true; break;
                    case "--vc-dryrun": o.VcDryRun = true; break;
                    case "--dir": o.Dir = next(); break;
                    case "--msi": o.Msi = next(); break;
                    case "--log": o.LogPath = next(); break;
                    case "--fit": o.Fit = next(); break;
                    case "--help": case "-h": case "/?": case "-?": o.Help = true; break;
                    default: o.Unknown.Add(raw); break;
                }
            }
            return o;
        }
    }

    internal sealed class SetupException : Exception
    {
        public readonly int Stage;
        public readonly string Headline;
        public readonly string[] Lines;
        public readonly int ExitCode;

        public SetupException(int stage, string headline, int exitCode, params string[] lines) : base(headline)
        {
            Stage = stage;
            Headline = headline;
            ExitCode = exitCode;
            Lines = lines.Where(l => !string.IsNullOrWhiteSpace(l)).ToArray();
        }
    }

    internal interface IReporter
    {
        void Stage(int index, StageState state, string detail);
        void Status(string text, string right, StatusKind kind);
        void Progress(double pct);
        void Note(string text);
    }

    internal sealed class LogReporter : IReporter
    {
        public void Stage(int index, StageState state, string detail) { }
        public void Status(string text, string right, StatusKind kind) { }
        public void Progress(double pct) { }
        public void Note(string text) { }
    }

    internal static class Log
    {
        private static readonly object Gate = new object();
        public static string Path { get; private set; }

        public static void Init(string path)
        {
            Path = path;
            try { Directory.CreateDirectory(System.IO.Path.GetDirectoryName(System.IO.Path.GetFullPath(path))); } catch { }
        }

        public static void Write(string message)
        {
            if (Path == null) return;
            try
            {
                lock (Gate)
                {
                    File.AppendAllText(Path, DateTime.Now.ToString("HH:mm:ss.fff") + "  " + message + "\r\n", new UTF8Encoding(false));
                }
            }
            catch { }
        }
    }

    internal static class Fmt
    {
        public static string Size(double b)
        {
            if (b >= 1048576) return (b / 1048576).ToString("N1") + " MB";
            if (b >= 1024) return (b / 1024).ToString("N0") + " KB";
            return b.ToString("N0") + " B";
        }

        public static string Eta(double seconds)
        {
            int s = (int)Math.Max(0, seconds);
            return (s / 60) + ":" + (s % 60).ToString("00");
        }

        public static string ShortPath(string p)
        {
            string local = Environment.GetEnvironmentVariable("LOCALAPPDATA");
            if (!string.IsNullOrEmpty(local) && p != null && p.StartsWith(local, StringComparison.OrdinalIgnoreCase)) return "%LOCALAPPDATA%" + p.Substring(local.Length);
            return p;
        }
    }

    internal static class Net
    {
        public static void Init()
        {
            try
            {
                ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
                ServicePointManager.Expect100Continue = false;
                ServicePointManager.DefaultConnectionLimit = 8;
            }
            catch { }
        }

        public static string ProxyUrl;

        public static HttpWebRequest Open(string url, int timeoutMs)
        {
            var rq = (HttpWebRequest)WebRequest.Create(url);
            rq.UserAgent = "boundless-websetup/" + Const.Version;
            rq.Timeout = timeoutMs;
            rq.ReadWriteTimeout = timeoutMs;
            rq.AutomaticDecompression = DecompressionMethods.None;
            if (!string.IsNullOrWhiteSpace(ProxyUrl)) rq.Proxy = new WebProxy(ProxyUrl);
            else try
            {
                var proxy = WebRequest.GetSystemWebProxy();
                if (proxy != null) { proxy.Credentials = CredentialCache.DefaultCredentials; rq.Proxy = proxy; }
            }
            catch { }
            return rq;
        }

        public static string GetText(string url, string accept)
        {
            var rq = Open(url, 25000);
            rq.AutomaticDecompression = DecompressionMethods.GZip | DecompressionMethods.Deflate;
            if (accept != null) rq.Accept = accept;
            using (var rs = (HttpWebResponse)rq.GetResponse())
            using (var sr = new StreamReader(rs.GetResponseStream(), Encoding.UTF8))
            {
                return sr.ReadToEnd();
            }
        }

        public static int StatusOf(Exception e)
        {
            var we = e as WebException;
            var hr = we == null ? null : we.Response as HttpWebResponse;
            return hr == null ? 0 : (int)hr.StatusCode;
        }

        // Asks for the first byte only and returns the whole size, or -1 when the file is not there.
        public static long Probe(string url)
        {
            try
            {
                var rq = Open(url, 20000);
                rq.AddRange(0, 0);
                using (var rs = (HttpWebResponse)rq.GetResponse())
                {
                    string cr = rs.Headers["Content-Range"];
                    long total;
                    if (cr != null && cr.Contains("/") && long.TryParse(cr.Substring(cr.IndexOf('/') + 1), out total)) return total;
                    return rs.ContentLength > 0 ? rs.ContentLength : 0;
                }
            }
            catch (Exception e)
            {
                Log.Write("probe " + url + " failed: " + e.Message);
                return -1;
            }
        }
    }

    internal sealed class Release
    {
        public string Tag, Version, AssetName, AssetUrl, SumsUrl, Digest, Source;
        public long Size;
        public int Build;
    }

    internal sealed class Installed
    {
        public bool Found, Legacy;
        public string Version, Code, Dir, Exe;
        public int Build;

        public static Installed Detect(string defaultDir)
        {
            var r = new Installed { Dir = defaultDir, Exe = Path.Combine(defaultDir, "Reader.exe") };
            var views = new[]
            {
                new KeyValuePair<RegistryHive, RegistryView>(RegistryHive.CurrentUser, RegistryView.Registry64),
                new KeyValuePair<RegistryHive, RegistryView>(RegistryHive.LocalMachine, RegistryView.Registry64),
                new KeyValuePair<RegistryHive, RegistryView>(RegistryHive.LocalMachine, RegistryView.Registry32),
            };
            foreach (var v in views)
            {
                try
                {
                    using (var bk = RegistryKey.OpenBaseKey(v.Key, v.Value))
                    using (var k = bk.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall"))
                    {
                        if (k == null) continue;
                        foreach (string name in k.GetSubKeyNames())
                        {
                            using (var sk = k.OpenSubKey(name))
                            {
                                if (sk == null) continue;
                                string dn = sk.GetValue("DisplayName") as string;
                                string us = sk.GetValue("UninstallString") as string;
                                if (dn == null || !(dn.Equals("Reader", StringComparison.OrdinalIgnoreCase) || dn.Equals("Boundless", StringComparison.OrdinalIgnoreCase))) continue;
                                if (us == null || us.IndexOf("MsiExec", StringComparison.OrdinalIgnoreCase) < 0) continue;
                                r.Found = true;
                                r.Version = Convert.ToString(sk.GetValue("DisplayVersion"));
                                var m = Regex.Match(us, @"(\{[0-9A-Fa-f-]{36}\})");
                                if (m.Success) r.Code = m.Groups[1].Value;
                                string loc = sk.GetValue("InstallLocation") as string;
                                string icon = sk.GetValue("DisplayIcon") as string;
                                if (!string.IsNullOrWhiteSpace(loc)) r.Dir = loc.TrimEnd('\\');
                                else if (!string.IsNullOrWhiteSpace(icon))
                                {
                                    string ip = icon.Split(',')[0].Trim('"');
                                    if ((ip.EndsWith("Reader.exe", StringComparison.OrdinalIgnoreCase) || ip.EndsWith("Boundless.exe", StringComparison.OrdinalIgnoreCase)) && File.Exists(ip)) r.Dir = Path.GetDirectoryName(ip);
                                }
                            }
                        }
                    }
                }
                catch (Exception e) { Log.Write("registry scan: " + e.Message); }
            }
            // Reader.exe since the rename; an install from before still has Boundless.exe until the new MSI replaces it.
            r.Exe = Path.Combine(r.Dir, "Reader.exe");
            if (!File.Exists(r.Exe) && File.Exists(Path.Combine(r.Dir, "Boundless.exe"))) r.Exe = Path.Combine(r.Dir, "Boundless.exe");
            if (!r.Found && File.Exists(r.Exe))
            {
                r.Found = true;
                r.Version = FileVersionInfo.GetVersionInfo(r.Exe).ProductVersion;
            }
            string legacyExe = Path.Combine(defaultDir, "boundless.exe");
            if (File.Exists(Path.Combine(defaultDir, "flutter_windows.dll")))
            {
                r.Found = true;
                r.Legacy = true;
                if (File.Exists(legacyExe)) r.Version = FileVersionInfo.GetVersionInfo(legacyExe).ProductVersion;
            }
            var bm = Regex.Match(r.Version ?? "", @"^(\d+)\.(\d+)\.(\d+)");
            if (bm.Success && !r.Legacy) r.Build = int.Parse(bm.Groups[3].Value);
            return r;
        }
    }

    internal sealed class Requirements
    {
        public int WinBuild;
        public bool VcOk, Browser;
        public string VcVersion = "";
        public List<string> Missing = new List<string>();
        public List<string> Gpu = new List<string>();
        public string GpuNote = "";
        public double FreeGb = -1;

        public static Requirements Test(string installDir)
        {
            var r = new Requirements { WinBuild = Environment.OSVersion.Version.Build };
            string sys = Environment.Is64BitProcess ? Path.Combine(Environment.GetEnvironmentVariable("SystemRoot"), "System32") : Path.Combine(Environment.GetEnvironmentVariable("SystemRoot"), "Sysnative");
            Version ver = null;
            foreach (string n in new[] { "vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll" })
            {
                string f = Path.Combine(sys, n);
                if (File.Exists(f))
                {
                    if (n == "vcruntime140.dll")
                    {
                        var v = FileVersionInfo.GetVersionInfo(f);
                        ver = new Version(v.FileMajorPart, v.FileMinorPart, v.FileBuildPart, v.FilePrivatePart);
                    }
                }
                else r.Missing.Add(n);
            }
            if (ver != null) r.VcVersion = ver.ToString();
            r.VcOk = r.Missing.Count == 0 && ver != null && ver >= new Version(14, 28, 0, 0);
            try
            {
                using (var s = new ManagementObjectSearcher("SELECT Name, DriverVersion, DriverDate FROM Win32_VideoController"))
                {
                    foreach (ManagementBaseObject g in s.Get())
                    {
                        string name = Convert.ToString(g["Name"]);
                        string d = "";
                        try { if (g["DriverDate"] != null) d = ManagementDateTimeConverter.ToDateTime(Convert.ToString(g["DriverDate"])).ToString("yyyy-MM-dd"); } catch { }
                        r.Gpu.Add(name + " (driver " + Convert.ToString(g["DriverVersion"]) + " " + d + ")");
                        if (Regex.IsMatch(name ?? "", "Basic Display|Basic Render")) r.GpuNote = "No graphics driver is installed. Update it from Windows Update or NVIDIA, AMD or Intel.";
                    }
                }
            }
            catch (Exception e) { Log.Write("gpu query failed: " + e.Message); }
            string pf = Environment.GetEnvironmentVariable("ProgramFiles");
            string pf86 = Environment.GetEnvironmentVariable("ProgramFiles(x86)");
            string la = Environment.GetEnvironmentVariable("LOCALAPPDATA");
            foreach (string p in new[]
            {
                pf + @"\Microsoft\Edge\Application\msedge.exe", pf86 + @"\Microsoft\Edge\Application\msedge.exe",
                pf + @"\Google\Chrome\Application\chrome.exe", pf86 + @"\Google\Chrome\Application\chrome.exe", la + @"\Google\Chrome\Application\chrome.exe",
            })
            {
                if (p.Length > 20 && File.Exists(p)) { r.Browser = true; break; }
            }
            try
            {
                string root = Path.GetPathRoot(Path.GetFullPath(installDir));
                r.FreeGb = Math.Round(new DriveInfo(root).AvailableFreeSpace / 1073741824.0, 1);
            }
            catch { }
            return r;
        }

        public string Summary()
        {
            return "windows build " + WinBuild + " | vc runtime " + (VcOk ? "ok " + VcVersion : "MISSING or old (" + VcVersion + ") " + string.Join(",", Missing)) +
                   " | gpu " + string.Join("; ", Gpu) + " | browser " + Browser + " | free GB " + FreeGb.ToString("0.0");
        }
    }

    internal static class Trust
    {
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        private struct FileInfo { public uint cbStruct; public string path; public IntPtr hFile; public IntPtr known; }

        [StructLayout(LayoutKind.Sequential)]
        private struct Data
        {
            public uint cbStruct; public IntPtr policy; public IntPtr sip; public uint ui; public uint revoke; public uint union;
            public IntPtr file; public uint action; public IntPtr state; public IntPtr url; public uint flags; public uint context; public IntPtr settings;
        }

        [DllImport("wintrust.dll", CharSet = CharSet.Unicode)]
        private static extern int WinVerifyTrust(IntPtr hwnd, ref Guid action, ref Data data);

        // True when Windows accepts the signature on the file. Revocation is not checked, so it also works offline.
        public static bool IsValid(string path)
        {
            var fi = new FileInfo { cbStruct = (uint)Marshal.SizeOf(typeof(FileInfo)), path = path };
            IntPtr pf = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(FileInfo)));
            try
            {
                Marshal.StructureToPtr(fi, pf, false);
                var d = new Data { cbStruct = (uint)Marshal.SizeOf(typeof(Data)), ui = 2, revoke = 0, union = 1, file = pf, action = 1 };
                Guid g = new Guid("00AAC56B-CD44-11d0-8CC2-00C04FC295EE");
                int rc = WinVerifyTrust(new IntPtr(-1), ref g, ref d);
                d.action = 2;
                WinVerifyTrust(new IntPtr(-1), ref g, ref d);
                Log.Write("WinVerifyTrust " + path + " -> 0x" + rc.ToString("X"));
                return rc == 0;
            }
            catch (Exception e) { Log.Write("WinVerifyTrust failed: " + e.Message); return false; }
            finally { Marshal.FreeHGlobal(pf); }
        }

        public static string Signer(string path)
        {
            try { return new X509Certificate2(X509Certificate.CreateFromSignedFile(path)).Subject; }
            catch { return ""; }
        }
    }

    internal static class MsiFile
    {
        [DllImport("msi.dll", CharSet = CharSet.Unicode)] private static extern int MsiOpenDatabaseW(string path, IntPtr mode, out IntPtr db);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)] private static extern int MsiDatabaseOpenViewW(IntPtr db, string query, out IntPtr view);
        [DllImport("msi.dll")] private static extern int MsiViewExecute(IntPtr view, IntPtr record);
        [DllImport("msi.dll")] private static extern int MsiViewFetch(IntPtr view, out IntPtr record);
        [DllImport("msi.dll", CharSet = CharSet.Unicode)] private static extern int MsiRecordGetStringW(IntPtr record, uint field, StringBuilder value, ref uint size);
        [DllImport("msi.dll")] private static extern int MsiCloseHandle(IntPtr h);

        public static string Property(string path, string name)
        {
            IntPtr db = IntPtr.Zero, view = IntPtr.Zero, rec = IntPtr.Zero;
            try
            {
                if (MsiOpenDatabaseW(path, IntPtr.Zero, out db) != 0) return null;
                if (MsiDatabaseOpenViewW(db, "SELECT `Value` FROM `Property` WHERE `Property`='" + name + "'", out view) != 0) return null;
                if (MsiViewExecute(view, IntPtr.Zero) != 0) return null;
                if (MsiViewFetch(view, out rec) != 0) return null;
                var sb = new StringBuilder(256);
                uint size = 256;
                return MsiRecordGetStringW(rec, 1, sb, ref size) == 0 ? sb.ToString() : null;
            }
            catch { return null; }
            finally
            {
                if (rec != IntPtr.Zero) MsiCloseHandle(rec);
                if (view != IntPtr.Zero) MsiCloseHandle(view);
                if (db != IntPtr.Zero) MsiCloseHandle(db);
            }
        }
    }

    internal sealed class Engine
    {
        public static readonly string[] StageNames = { "Check for updates", "Download", "Verify checksum", "Close and back up", "Install", "All set" };

        public readonly Options Opt;
        public readonly IReporter R;
        public volatile bool Cancel;
        public volatile bool Installing;
        public string InstallDir, DataDir, Stamp, DefaultDir;
        public Installed Inst = new Installed();
        public Release Latest;
        public Relation Rel;
        public Requirements Req;
        public string Note0 = "";
        public string InstLabel;
        public string LocalMsi;
        public bool UsedLocal;
        public int CurStage;
        public readonly Dictionary<int, string> BuildToTag = new Dictionary<int, string>();
        private int keep = 5;
        private string statusText = "";

        public Engine(Options o, IReporter r)
        {
            Opt = o;
            R = r;
            Stamp = DateTime.Now.ToString("yyyyMMdd-HHmmss");
            string local = Environment.GetEnvironmentVariable("LOCALAPPDATA") ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), @"AppData\Local");
            DefaultDir = Path.Combine(local, @"Programs\Reader");
            InstallDir = (string.IsNullOrWhiteSpace(o.Dir) ? DefaultDir : o.Dir).TrimEnd('\\');
            string dd = Environment.GetEnvironmentVariable("BOUNDLESS_DATA_DIR");
            DataDir = string.IsNullOrWhiteSpace(dd) ? Path.Combine(local, "Boundless") : dd;
            int k;
            if (int.TryParse(Environment.GetEnvironmentVariable("BOUNDLESS_BACKUPS"), out k) && k >= 0) keep = k;
        }

        // ---- small helpers -------------------------------------------------------------------------
        private void Stage(int i, StageState s, string detail)
        {
            CurStage = i;
            Log.Write("stage " + i + " " + StageNames[i] + " " + s + ": " + detail);
            R.Stage(i, s, detail);
        }

        private void Status(string text, string right, StatusKind kind)
        {
            statusText = text;
            R.Status(text, right, kind);
        }

        private void Nap(int ms)
        {
            int total = (int)(ms * (Opt.Demo ? Opt.DemoSpeed : 1.0));
            var t0 = Environment.TickCount;
            while (Environment.TickCount - t0 < total)
            {
                ThrowIfCancelled();
                Thread.Sleep(20);
            }
        }

        private void ThrowIfCancelled()
        {
            if (Cancel) throw new OperationCanceledException();
        }

        private static string Str(object o, string key)
        {
            var d = o as Dictionary<string, object>;
            object v;
            return d != null && d.TryGetValue(key, out v) && v != null ? Convert.ToString(v) : null;
        }

        private static object Obj(object o, string key)
        {
            var d = o as Dictionary<string, object>;
            object v;
            return d != null && d.TryGetValue(key, out v) ? v : null;
        }

        private static int VersionCode(string body)
        {
            var m = Regex.Match(body ?? "", @"version code (\d+)");
            return m.Success ? int.Parse(m.Groups[1].Value) : 0;
        }

        private static string TagToVersion(string tag)
        {
            return Regex.Replace(tag ?? "", "^(release-)?v", "");
        }

        // ---- 1. check -------------------------------------------------------------------------------
        public void Check()
        {
            Log.Write("Boundless Setup " + Const.Version + " on " + Environment.OSVersion.VersionString + ", demo " + Opt.Demo);
            Log.Write("install dir " + InstallDir + ", data dir " + DataDir);
            if (Environment.OSVersion.Version.Major < 10) throw new SetupException(0, "Reader needs Windows 10 or later.", 1, "Update Windows, then run setup again.");
            if (!Environment.Is64BitOperatingSystem) throw new SetupException(0, "Reader for Windows needs a 64-bit PC.", 1);

            if (Opt.Demo)
            {
                DemoCheck();
                return;
            }

            Inst = Installed.Detect(DefaultDir);
            if (Inst.Found && string.IsNullOrWhiteSpace(Opt.Dir) && !string.IsNullOrEmpty(Inst.Dir) && Directory.Exists(Inst.Dir)) InstallDir = Inst.Dir;

            LocalMsi = FindLocalMsi();
            if (LocalMsi != null) LocalCheck();
            else OnlineCheck();

            Req = Requirements.Test(InstallDir);
            Log.Write("requirements: " + Req.Summary());
            if (Req.WinBuild < 17763) throw new SetupException(0, "Reader needs Windows 10 version 1809 or later.", 1, "Update Windows, then run setup again.");
            if (Req.FreeGb >= 0 && Req.FreeGb < 1.5) throw new SetupException(0, "There is not enough free disk space.", 1, Req.FreeGb.ToString("0.0") + " GB is free on the install drive and 1.5 GB is needed.");
            Note0 = "";
            if (!string.IsNullOrEmpty(Req.GpuNote)) Note0 = Req.GpuNote;
            else if (!Req.Browser) Note0 = "Microsoft Edge or Chrome was not found. It is only needed for the human check some sources ask for.";
            ComputeRelation();
        }

        private void ComputeRelation()
        {
            InstLabel = null;
            if (Inst.Found)
            {
                if (Inst.Legacy) InstLabel = Inst.Version + " (older app)";
                else if (Inst.Build > 0 && BuildToTag.ContainsKey(Inst.Build)) InstLabel = BuildToTag[Inst.Build];
                else InstLabel = Inst.Version;
            }
            Log.Write("installed: " + (Inst.Found ? InstLabel + " (product " + Inst.Version + ", code " + Inst.Code + ", legacy " + Inst.Legacy + ")" : "none"));
            Log.Write("latest: " + Latest.Version + " (build " + Latest.Build + ", source " + Latest.Source + ")");
            Rel = Relation.Fresh;
            if (Inst.Found)
            {
                if (Inst.Legacy) Rel = Relation.Update;
                else if (Latest.Build > 0 && Inst.Build > 0)
                {
                    if (Inst.Build == Latest.Build) Rel = Relation.Same;
                    else if (Inst.Build > Latest.Build) Rel = Relation.Newer;
                    else Rel = Relation.Update;
                }
                else if (InstLabel == Latest.Version) Rel = Relation.Same;
                else Rel = Relation.Update;
            }
        }

        private string FindLocalMsi()
        {
            if (!string.IsNullOrWhiteSpace(Opt.Msi))
            {
                string p = Path.GetFullPath(Opt.Msi);
                if (!File.Exists(p)) throw new SetupException(0, "The installer file was not found.", 1, p, "Check the path given with --msi.");
                return p;
            }
            try
            {
                string dir = Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location);
                var found = Directory.GetFiles(dir, "boundless*.msi").OrderByDescending(f => new FileInfo(f).LastWriteTimeUtc).FirstOrDefault();
                if (found != null) { Log.Write("found an installer next to setup: " + found); return found; }
            }
            catch { }
            return null;
        }

        private void LocalCheck()
        {
            UsedLocal = true;
            string pv = MsiFile.Property(LocalMsi, "ProductVersion");
            Log.Write("local msi " + LocalMsi + ", product version " + pv);
            var m = Regex.Match(pv ?? "", @"^(\d+)\.(\d+)\.(\d+)");
            Latest = new Release
            {
                Tag = "local", Version = pv ?? "local", AssetName = Path.GetFileName(LocalMsi), Size = new FileInfo(LocalMsi).Length,
                Build = m.Success ? int.Parse(m.Groups[3].Value) : 0, Source = "local",
            };
            if (Inst.Found && Inst.Build > 0 && Latest.Build > 0 && Inst.Build == Latest.Build) BuildToTag[Inst.Build] = Latest.Version;
        }

        private void OnlineCheck()
        {
            Release rel = null;
            int apiStatus = 0;
            string problem = null;
            if (!Opt.NoApi)
            {
                try { rel = FromApi(); }
                catch (SetupException) { throw; }
                catch (Exception e)
                {
                    apiStatus = Net.StatusOf(e);
                    problem = e.Message;
                    Log.Write("GitHub API failed (" + apiStatus + "): " + e.Message);
                }
            }
            else Log.Write("API skipped by --no-api");
            if (rel == null)
            {
                try { rel = FromFeed(); }
                catch (SetupException) { throw; }
                catch (Exception e)
                {
                    problem = problem ?? e.Message;
                    Log.Write("release feed failed: " + e.Message);
                }
            }
            if (rel == null)
            {
                if (apiStatus == 403 || apiStatus == 429) throw new SetupException(0, "GitHub is limiting requests from this network.", 3, "Wait a few minutes and run setup again.");
                throw new SetupException(0, "Could not reach GitHub.", 3, "Check your internet connection and try again.", problem);
            }
            Latest = rel;
        }

        // A file of this project's releases, under the repo's name now or the one it had before the rename.
        internal static bool IsReleaseUrl(string url)
        {
            return url.StartsWith("https://github.com/" + Const.Repo + "/releases/download/", StringComparison.Ordinal)
                || url.StartsWith("https://github.com/" + Const.OldRepo + "/releases/download/", StringComparison.Ordinal);
        }

        private Release FromApi()
        {
            string json = Net.GetText("https://api.github.com/repos/" + Const.Repo + "/releases?per_page=30", "application/vnd.github+json");
            var ser = new JavaScriptSerializer { MaxJsonLength = int.MaxValue, RecursionLimit = 100 };
            var list = ser.DeserializeObject(json) as object[];
            if (list == null) throw new InvalidDataException("GitHub sent an answer setup does not understand.");
            Release first = null;
            foreach (object rel in list)
            {
                object draft = Obj(rel, "draft");
                if (draft is bool && (bool)draft) continue;
                object assets = Obj(rel, "assets");
                var arr = assets as object[];
                if (arr == null) continue;
                object msi = arr.FirstOrDefault(a => Regex.IsMatch(Str(a, "name") ?? "", @"^boundless-v.*-windows-x64\.msi$", RegexOptions.IgnoreCase));
                if (msi == null) continue;
                int code = VersionCode(Str(rel, "body"));
                string tag = Str(rel, "tag_name");
                if (code > 0) BuildToTag[code] = TagToVersion(tag);
                if (first != null) continue;
                if (!Regex.IsMatch(tag ?? "", "^[0-9A-Za-z._-]+$")) throw new SetupException(0, "GitHub sent a release setup does not understand.", 1, tag);
                string url = Str(msi, "browser_download_url") ?? "";
                if (!IsReleaseUrl(url))
                    throw new SetupException(0, "The release points somewhere unexpected, so nothing was downloaded.", 1, url);
                object sums = arr.FirstOrDefault(a => Str(a, "name") == "SHA256SUMS.txt");
                string digest = Str(msi, "digest");
                var dm = Regex.Match(digest ?? "", "^sha256:([0-9a-f]{64})$");
                long size;
                long.TryParse(Str(msi, "size"), out size);
                first = new Release
                {
                    Tag = tag, Version = TagToVersion(tag), AssetName = Str(msi, "name"), AssetUrl = url, Size = size, Build = code,
                    SumsUrl = sums == null ? null : Str(sums, "browser_download_url"), Digest = dm.Success ? dm.Groups[1].Value : null, Source = "api",
                };
            }
            if (first == null) throw new SetupException(0, "This release has no Windows download yet.", 1, "Try again later, or ask in the Discord.");
            return first;
        }

        // Used when the API refuses (rate limit): the public Atom feed names the newest tag and the file names follow a rule.
        private Release FromFeed()
        {
            string xml = Net.GetText("https://github.com/" + Const.Repo + "/releases.atom", "application/atom+xml");
            var doc = XDocument.Parse(xml);
            XNamespace a = "http://www.w3.org/2005/Atom";
            Release first = null;
            foreach (var e in doc.Root.Elements(a + "entry").Take(12))
            {
                string href = e.Elements(a + "link").Select(l => (string)l.Attribute("href")).FirstOrDefault(h => h != null && h.Contains("/releases/tag/"));
                if (href == null) continue;
                string tag = Uri.UnescapeDataString(href.Substring(href.LastIndexOf("/releases/tag/", StringComparison.Ordinal) + 14));
                if (!Regex.IsMatch(tag, "^[0-9A-Za-z._-]+$")) continue;
                int code = VersionCode((string)e.Element(a + "content"));
                string ver = TagToVersion(tag);
                if (code > 0) BuildToTag[code] = ver;
                if (first != null) continue;
                foreach (string name in new[] { "boundless-" + tag + "-windows-x64.msi", "boundless-v" + ver + "-windows-x64.msi" }.Distinct())
                {
                    string url = "https://github.com/" + Const.Repo + "/releases/download/" + tag + "/" + name;
                    long size = Net.Probe(url);
                    if (size < 0) continue;
                    first = new Release
                    {
                        Tag = tag, Version = ver, AssetName = name, AssetUrl = url, Size = size, Build = code,
                        SumsUrl = "https://github.com/" + Const.Repo + "/releases/download/" + tag + "/SHA256SUMS.txt", Source = "feed",
                    };
                    break;
                }
            }
            if (first == null) throw new SetupException(0, "This release has no Windows download yet.", 1, "Try again later, or ask in the Discord.");
            Log.Write("release from the feed: " + first.Tag + ", " + first.AssetName + ", " + first.Size + " bytes");
            return first;
        }

        private void DemoCheck()
        {
            Nap(1400);
            string sc = Opt.DemoScenario;
            Inst = new Installed { Found = sc != "fresh", Version = "3.4.171", Build = 171, Dir = InstallDir, Exe = Path.Combine(InstallDir, "Reader.exe") };
            BuildToTag[171] = "3.4.2";
            Latest = sc == "same"
                ? new Release { Tag = "v3.4.2", Version = "3.4.2", Build = 171, AssetName = "boundless-v3.4.2-windows-x64.msi", Size = 304149171, Source = "demo" }
                : new Release { Tag = "v3.5.0", Version = "3.5.0", Build = 180, AssetName = "boundless-v3.5.0-windows-x64.msi", Size = 304149171, Source = "demo" };
            Req = new Requirements { WinBuild = Environment.OSVersion.Version.Build, VcOk = true, VcVersion = "14.44.35211.0", Browser = true, FreeGb = 100 };
            ComputeRelation();
        }

        // ---- 2 to 6. the run ----------------------------------------------------------------------
        public void Run(bool reinstall)
        {
            string tmp = null;
            try
            {
                Status("Checking this PC", "", StatusKind.Text);
                R.Progress(-1);
                Stage(0, StageState.Active, "checking this PC");
                if (Opt.Demo) Nap(900);
                else PrepareRuntime();
                ThrowIfCancelled();
                string label = Rel == Relation.Update ? InstLabel + "  to  " + Latest.Version : "Reader " + Latest.Version;
                Stage(0, StageState.Done, label);

                tmp = Path.Combine(Path.GetTempPath(), "boundless-" + Guid.NewGuid().ToString("N"));
                if (!Opt.Demo) Directory.CreateDirectory(tmp);
                string msi = Path.Combine(tmp, "Boundless.msi");
                double total = Latest.Size;

                // 2. download
                Stage(1, StageState.Active, "starting");
                Status("Downloading Reader " + Latest.Version, "0%", StatusKind.Text);
                R.Progress(0);
                if (Opt.Demo) DemoDownload(total);
                else if (UsedLocal)
                {
                    File.Copy(LocalMsi, msi, true);
                    R.Progress(1);
                }
                else DownloadMsi(msi);
                Stage(1, StageState.Done, UsedLocal ? "Local file, " + Fmt.Size(total) : Fmt.Size(total));
                R.Progress(1);

                // 3. verify
                ThrowIfCancelled();
                Stage(2, StageState.Active, "SHA-256");
                Status("Verifying the download", "", StatusKind.Text);
                R.Progress(-1);
                if (Opt.Demo) { Nap(1500); Stage(2, StageState.Done, "Checksum matches"); }
                else if (UsedLocal) Stage(2, StageState.Done, "Local file, not checked");
                else VerifyMsi(msi);

                if (Opt.VerifyOnly)
                {
                    Log.Write("verify-only: stopping before the install");
                    R.Progress(1);
                    Status("Downloaded and checked, nothing was installed", "", StatusKind.Ok);
                    R.Note("The installer for " + Latest.Version + " was downloaded, its SHA-256 was checked, and it was thrown away.");
                    return;
                }

                // 4. close and back up
                ThrowIfCancelled();
                Stage(3, StageState.Active, "checking");
                Status("Closing Reader and saving your library", "", StatusKind.Text);
                R.Progress(-1);
                string detail;
                if (Opt.Demo) { Nap(1700); detail = "Library saved, 2.0 MB"; }
                else
                {
                    bool closed = CloseApp();
                    long bytes = -1;
                    try { bytes = BackupLibrary(string.IsNullOrEmpty(InstLabel) ? "first" : InstLabel); }
                    catch (Exception e) { Log.Write("backup failed: " + e.Message); }
                    if (bytes >= 0) detail = "Library saved, " + Fmt.Size(bytes);
                    else if (File.Exists(Path.Combine(DataDir, "boundless.db"))) detail = "Backup skipped, see the log";
                    else detail = "No library to save yet";
                    if (closed) detail = "Closed the app. " + detail;
                }
                Stage(3, StageState.Done, detail);

                // 5. install
                ThrowIfCancelled();
                Installing = true;
                Stage(4, StageState.Active, "starting");
                Status("Installing Reader " + Latest.Version, "", StatusKind.Text);
                R.Progress(-1);
                if (Opt.Demo)
                {
                    Nap(3200);
                    if (Opt.DemoFail) throw new SetupException(4, "The installer could not finish.", 1, "Windows Installer hit a fatal error (1603).", "Close Reader and the setup window, then retry.");
                }
                else InstallMsi(msi, reinstall);
                Installing = false;
                Stage(4, StageState.Done, Fmt.ShortPath(InstallDir));
            }
            catch (SetupException e)
            {
                Installing = false;
                Log.Write("FAILED: " + e.Headline);
                foreach (string l in e.Lines) Log.Write("  " + l);
                throw;
            }
            catch (OperationCanceledException)
            {
                Installing = false;
                Log.Write("cancelled by the user");
                throw;
            }
            catch (Exception e)
            {
                Installing = false;
                Log.Write("UNEXPECTED: " + e);
                throw new SetupException(CurStage, "Something unexpected went wrong.", 1, e.Message);
            }
            finally
            {
                if (tmp != null) { try { Directory.Delete(tmp, true); } catch { } }
            }

            Stage(5, StageState.Done, "Ready to read");
            R.Progress(1);
            if (Opt.Demo) Status("Demo complete, nothing was installed", "", StatusKind.Ok);
            else if (Rel == Relation.Update) Status("Updated to Reader " + Latest.Version, "", StatusKind.Ok);
            else Status("Reader " + Latest.Version + " is installed", "", StatusKind.Ok);
            R.Note(string.IsNullOrEmpty(Note0) ? "Your library and settings live in %LOCALAPPDATA%\\Boundless." : Note0);
        }

        private void DemoDownload(double total)
        {
            int steps = 70;
            for (int i = 0; i <= steps; i++)
            {
                double f = i / (double)steps;
                R.Progress(f);
                R.Status("Downloading Reader " + Latest.Version, (f * 100).ToString("N0") + "%   " + Fmt.Size(6.2 * 1048576) + "/s   " + Fmt.Eta((1 - f) * total / (6.2 * 1048576)), StatusKind.Text);
                R.Stage(1, StageState.Active, Fmt.Size(total * f) + " of " + Fmt.Size(total));
                Nap(110);
            }
        }

        private void PrepareRuntime()
        {
            if (Req == null) return;
            if (Opt.VcForce) Req.VcOk = false;
            if (Req.VcOk) return;
            Status("Installing the Visual C++ runtime that Reader needs", "", StatusKind.Text);
            R.Stage(0, StageState.Active, "Microsoft Visual C++ runtime");
            string dir = Path.Combine(Path.GetTempPath(), "boundless-vc-" + Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(dir);
            string problem;
            try { problem = InstallVcRuntime(dir); }
            finally { try { Directory.Delete(dir, true); } catch { } }
            if (problem != null && problem != "dryrun")
            {
                Note0 = problem + " Install it with: winget install Microsoft.VCRedist.2015+.x64";
                Log.Write("vc runtime not installed: " + problem);
            }
            else
            {
                var again = Requirements.Test(InstallDir);
                Log.Write("requirements after the runtime: " + again.Summary());
            }
        }

        // Downloads Microsoft's own installer of the runtime, checks Windows accepts its signature and that Microsoft signed it, then runs it.
        private string InstallVcRuntime(string dir)
        {
            string exe = Path.Combine(dir, "vc_redist.x64.exe");
            try { Download("https://aka.ms/vs/17/release/vc_redist.x64.exe", exe, 0, (have, total) => { if (total > 0) R.Progress(have / (double)total); }); }
            catch (OperationCanceledException) { throw; }
            catch (Exception e) { Log.Write("vc download failed: " + e.Message); return "Could not download the Visual C++ runtime."; }
            R.Progress(-1);
            string signer = Trust.Signer(exe);
            if (!Trust.IsValid(exe) || signer.IndexOf("O=Microsoft Corporation", StringComparison.Ordinal) < 0)
            {
                Log.Write("vc signature rejected, signer: " + signer);
                return "The runtime download is not signed by Microsoft, so it was not run.";
            }
            Log.Write("vc signature ok, signer: " + signer);
            if (Opt.VcDryRun) { Log.Write("vc dry run: signature ok, not running it"); return "dryrun"; }
            try
            {
                var psi = new ProcessStartInfo(exe, "/install /quiet /norestart") { UseShellExecute = true, Verb = "runas" };
                using (var p = Process.Start(psi))
                {
                    while (!p.WaitForExit(200)) ThrowIfCancelled();
                    Log.Write("vc installer exit " + p.ExitCode);
                    if (p.ExitCode == 0 || p.ExitCode == 3010 || p.ExitCode == 1638) return null;
                    return "The runtime installer stopped with code " + p.ExitCode + ".";
                }
            }
            catch (OperationCanceledException) { throw; }
            catch (Exception e)
            {
                Log.Write("vc installer not started: " + e.Message);
                return "The runtime installer was not allowed to run.";
            }
        }

        // ---- download -----------------------------------------------------------------------------
        private void DownloadMsi(string dest)
        {
            double lastB = 0, speed = 0;
            DateTime lastT = DateTime.UtcNow, lastUi = DateTime.MinValue;
            double sizeKnown = Latest.Size;
            try
            {
                Download(Latest.AssetUrl, dest, Latest.Size, (have, tot) =>
                {
                    DateTime now = DateTime.UtcNow;
                    double dt = (now - lastT).TotalSeconds;
                    if (dt >= 0.4)
                    {
                        double inst = (have - lastB) / dt;
                        speed = speed == 0 ? inst : speed * 0.8 + inst * 0.2;
                        lastT = now;
                        lastB = have;
                    }
                    if ((now - lastUi).TotalMilliseconds < 90 && have < tot) return;
                    lastUi = now;
                    double t = tot > 0 ? tot : sizeKnown;
                    if (t <= 0) return;
                    double f = Math.Min(1.0, have / t);
                    string eta = speed > 1 ? Fmt.Eta((t - have) / speed) : "--:--";
                    R.Progress(f);
                    R.Status("Downloading Reader " + Latest.Version, (f * 100).ToString("N0") + "%   " + Fmt.Size(speed) + "/s   " + eta, StatusKind.Text);
                    R.Stage(1, StageState.Active, Fmt.Size(have) + " of " + Fmt.Size(t));
                });
            }
            catch (OperationCanceledException) { throw; }
            catch (SetupException) { throw; }
            catch (Exception e)
            {
                Log.Write("download failed: " + e);
                throw new SetupException(1, "The download did not finish.", 3, "Check your connection and run setup again.", e.Message);
            }
        }

        private long Download(string url, string dest, long knownTotal, Action<long, long> onProgress)
        {
            long have = 0, total = knownTotal;
            int attempt = 0;
            using (var fs = new FileStream(dest, FileMode.Create, FileAccess.Write, FileShare.Read, 1 << 16))
            {
                var buf = new byte[1 << 18];
                while (true)
                {
                    ThrowIfCancelled();
                    try
                    {
                        var rq = Net.Open(url, 30000);
                        if (have > 0) rq.AddRange(have);
                        using (var rs = (HttpWebResponse)rq.GetResponse())
                        {
                            if (have > 0 && rs.StatusCode != HttpStatusCode.PartialContent) { have = 0; fs.SetLength(0); }
                            if (rs.ContentLength > 0) total = have + rs.ContentLength;
                            using (var s = rs.GetResponseStream())
                            {
                                int n;
                                while ((n = s.Read(buf, 0, buf.Length)) > 0)
                                {
                                    fs.Write(buf, 0, n);
                                    have += n;
                                    onProgress(have, total);
                                    ThrowIfCancelled();
                                }
                            }
                        }
                        if (total > 0 && have != total) throw new IOException("The connection closed early (" + have + " of " + total + " bytes).");
                        fs.Flush();
                        return have;
                    }
                    catch (OperationCanceledException) { throw; }
                    catch (Exception e)
                    {
                        int st = Net.StatusOf(e);
                        attempt++;
                        Log.Write("download attempt " + attempt + " failed at " + have + " bytes: " + e.Message);
                        if (attempt > 3 || (st >= 400 && st < 500 && st != 408 && st != 429 && st != 416)) throw;
                        for (int i = 0; i < 15; i++) { ThrowIfCancelled(); Thread.Sleep(100 * attempt); }
                    }
                }
            }
        }

        // ---- verify -------------------------------------------------------------------------------
        private void VerifyMsi(string msi)
        {
            string hash;
            try
            {
                using (var fs = new FileStream(msi, FileMode.Open, FileAccess.Read, FileShare.Read, 1 << 18))
                using (var sha = SHA256.Create())
                {
                    var buf = new byte[1 << 20];
                    long done = 0, len = fs.Length;
                    int n;
                    while ((n = fs.Read(buf, 0, buf.Length)) > 0)
                    {
                        sha.TransformBlock(buf, 0, n, null, 0);
                        done += n;
                        R.Progress(len > 0 ? done / (double)len : -1);
                        ThrowIfCancelled();
                    }
                    sha.TransformFinalBlock(buf, 0, 0);
                    hash = BitConverter.ToString(sha.Hash).Replace("-", "").ToLowerInvariant();
                }
            }
            catch (OperationCanceledException) { throw; }
            catch (Exception e) { throw new SetupException(2, "Could not check the download.", 1, e.Message); }
            R.Progress(-1);
            Log.Write("sha256 " + hash);
            string want = Latest.Digest;
            if (string.IsNullOrEmpty(want) && !string.IsNullOrEmpty(Latest.SumsUrl))
            {
                try
                {
                    string text = Net.GetText(Latest.SumsUrl, null);
                    foreach (string line in text.Split('\n'))
                    {
                        var parts = line.Trim().Split(new[] { ' ', '\t', '*' }, StringSplitOptions.RemoveEmptyEntries);
                        if (parts.Length >= 2 && parts[parts.Length - 1] == Latest.AssetName) { want = parts[0].ToLowerInvariant(); break; }
                    }
                }
                catch (Exception e) { throw new SetupException(2, "Could not check the download.", 1, e.Message); }
            }
            if (!string.IsNullOrEmpty(want))
            {
                if (want != hash) throw new SetupException(2, "The download does not match its published checksum.", 1, "Nothing was installed. Run setup again.");
                Stage(2, StageState.Done, "Checksum matches");
            }
            else Stage(2, StageState.Done, "No checksum published");
        }

        // ---- close and back up --------------------------------------------------------------------
        private static Process[] Running()
        {
            try { return Process.GetProcessesByName("Reader").Concat(Process.GetProcessesByName("Boundless")).ToArray(); } catch { return new Process[0]; }
        }

        public bool CloseApp()
        {
            var running = Running();
            if (running.Length == 0) return false;
            Log.Write("closing " + running.Length + " Boundless process(es)");
            foreach (var p in running) { try { p.CloseMainWindow(); } catch { } }
            var until = DateTime.UtcNow.AddSeconds(10);
            while (DateTime.UtcNow < until && Running().Length > 0) Thread.Sleep(150);
            foreach (var p in Running()) { try { p.Kill(); } catch { } }
            until = DateTime.UtcNow.AddSeconds(5);
            while (DateTime.UtcNow < until && Running().Length > 0) Thread.Sleep(150);
            return true;
        }

        private long BackupLibrary(string label)
        {
            string db = Path.Combine(DataDir, "boundless.db");
            if (!File.Exists(db)) return -1;
            string safe = Regex.Replace(label, "[^0-9A-Za-z._-]", "_");
            string dest = Path.Combine(DataDir, "backups", Stamp + "-" + safe);
            Directory.CreateDirectory(dest);
            long bytes = 0;
            foreach (string n in new[] { "boundless.db", "boundless.db-wal", "boundless.db-shm", "window.properties" })
            {
                string f = Path.Combine(DataDir, n);
                if (File.Exists(f)) { File.Copy(f, Path.Combine(dest, n), true); bytes += new FileInfo(f).Length; }
            }
            foreach (string d in new[] { "preferences", "secrets" })
            {
                string f = Path.Combine(DataDir, d);
                if (Directory.Exists(f)) bytes += CopyDir(f, Path.Combine(dest, d));
                else if (File.Exists(f)) { File.Copy(f, Path.Combine(dest, d), true); bytes += new FileInfo(f).Length; }
            }
            try
            {
                string root = Path.Combine(DataDir, "backups");
                foreach (var old in Directory.GetDirectories(root).Select(x => new DirectoryInfo(x)).OrderByDescending(x => x.Name).Skip(keep))
                {
                    try { old.Delete(true); } catch { }
                }
            }
            catch { }
            Log.Write("backup: " + dest + " (" + bytes + " bytes)");
            return bytes;
        }

        private static long CopyDir(string src, string dst)
        {
            long bytes = 0;
            Directory.CreateDirectory(dst);
            foreach (string f in Directory.GetFiles(src))
            {
                try { File.Copy(f, Path.Combine(dst, Path.GetFileName(f)), true); bytes += new FileInfo(f).Length; } catch (Exception e) { Log.Write("backup skipped " + f + ": " + e.Message); }
            }
            foreach (string d in Directory.GetDirectories(src)) bytes += CopyDir(d, Path.Combine(dst, Path.GetFileName(d)));
            return bytes;
        }

        // ---- msiexec ------------------------------------------------------------------------------
        private int RunMsiexec(string args, string detailWhileRunning)
        {
            Log.Write("msiexec " + args);
            var psi = new ProcessStartInfo("msiexec.exe", args) { UseShellExecute = false, CreateNoWindow = true };
            using (var p = Process.Start(psi))
            {
                var t0 = DateTime.UtcNow;
                while (!p.WaitForExit(250))
                    Status(statusText, ((int)(DateTime.UtcNow - t0).TotalSeconds) + "s", StatusKind.Text);
                p.WaitForExit();
                Log.Write("msiexec exit " + p.ExitCode);
                return p.ExitCode;
            }
        }

        private static bool Good(int code) { return code == 0 || code == 3010 || code == 1641; }

        private static string ReadLogText(string path)
        {
            if (!File.Exists(path)) return "";
            byte[] b = File.ReadAllBytes(path);
            if (b.Length >= 2 && b[0] == 0xFF && b[1] == 0xFE) return Encoding.Unicode.GetString(b);
            return Encoding.Default.GetString(b);
        }

        private static List<string> MsiProblem(string path)
        {
            string text = ReadLogText(path);
            var found = new List<string>();
            if (text.Length == 0) return found;
            string[] lines = text.Split(new[] { "\r\n", "\n" }, StringSplitOptions.None);
            foreach (string l in lines)
            {
                if (Regex.IsMatch(l, @"Error (\d{4})\.") || Regex.IsMatch(l, @"returned actual error code (\d+)") || l.Contains("cannot access the file") || l.Contains("being used by another process"))
                {
                    string t = Regex.Replace(l, @"^\s*MSI \([sc]\) \([0-9A-F:]+\) \[[0-9:]+\]:\s*", "").Trim();
                    if (t.Length > 0 && !found.Contains(t)) found.Add(t);
                }
            }
            if (found.Count > 3) found = found.Take(3).ToList();
            Log.Write("--- msi log tail (" + path + ") ---");
            foreach (string t in lines.Skip(Math.Max(0, lines.Length - 40))) Log.Write("  " + t);
            return found;
        }

        private static string Explain(int code)
        {
            switch (code)
            {
                case 1602: return "The install was cancelled.";
                case 1603: return "Windows Installer hit a fatal error (1603).";
                case 1618: return "Another install is already running (1618). Wait for it to finish.";
                case 1619: return "The installer file could not be opened (1619).";
                case 1620: return "The installer file is damaged (1620).";
                case 1622: return "The installer log could not be written (1622).";
                case 1625: return "This computer blocks the install by policy (1625).";
                case 1638: return "Another version of Reader is installed (1638).";
                case 1925: return "This needs administrator rights (1925).";
                default: return "Windows Installer stopped with code " + code + ".";
            }
        }

        private void InstallMsi(string msi, bool reinstall)
        {
            string tp = Path.GetTempPath();
            string msiLog = Path.Combine(tp, "Boundless-msi-" + Stamp + ".log");
            string installArgs = "/i \"" + msi + "\" /qn /norestart INSTALLDIR=\"" + InstallDir + "\" /l*v \"" + msiLog + "\"";
            string uninstallArgs = string.IsNullOrEmpty(Inst.Code) ? null : "/x " + Inst.Code + " /qn /norestart /l*v \"" + Path.Combine(tp, "Boundless-msi-remove-" + Stamp + ".log") + "\"";
            R.Stage(4, StageState.Active, Fmt.ShortPath(InstallDir));
            int code;
            if (reinstall && uninstallArgs != null)
            {
                R.Stage(4, StageState.Active, "removing the old copy");
                RunMsiexec(uninstallArgs, null);
                R.Stage(4, StageState.Active, Fmt.ShortPath(InstallDir));
            }
            int busy = 0;
            while (true)
            {
                code = RunMsiexec(installArgs, null);
                if (code == 1618 && busy < 3)
                {
                    busy++;
                    R.Stage(4, StageState.Active, "waiting for another install");
                    for (int i = 0; i < 150; i++) Thread.Sleep(100);
                    continue;
                }
                break;
            }
            if (!Good(code))
            {
                Log.Write("first attempt failed with " + code + ", cleaning up and trying again");
                MsiProblem(msiLog);
                R.Stage(4, StageState.Active, "cleaning up and trying again");
                CloseApp();
                if (uninstallArgs != null) RunMsiexec(uninstallArgs, null);
                if (Directory.Exists(InstallDir) && (File.Exists(Path.Combine(InstallDir, "Reader.exe")) || File.Exists(Path.Combine(InstallDir, "Boundless.exe")) || File.Exists(Path.Combine(InstallDir, "boundless.exe")) || File.Exists(Path.Combine(InstallDir, "flutter_windows.dll"))))
                {
                    try { Directory.Delete(InstallDir, true); } catch (Exception e) { Log.Write("could not remove " + InstallDir + ": " + e.Message); }
                }
                R.Stage(4, StageState.Active, Fmt.ShortPath(InstallDir));
                string msiLog2 = Path.Combine(tp, "Boundless-msi-retry-" + Stamp + ".log");
                code = RunMsiexec("/i \"" + msi + "\" /qn /norestart INSTALLDIR=\"" + InstallDir + "\" /l*v \"" + msiLog2 + "\"", null);
                if (!Good(code))
                {
                    var why = MsiProblem(msiLog2);
                    var lines = new List<string> { Explain(code) };
                    lines.AddRange(why);
                    if (code == 1603 || code == 1925) lines.Add("Close Reader and the setup window, then retry.");
                    throw new SetupException(4, "The installer could not finish.", 1, lines.Take(2).ToArray());
                }
            }
            string newExe = Path.Combine(InstallDir, "Reader.exe");
            if (!File.Exists(newExe)) throw new SetupException(4, "The install finished but Reader.exe is missing.", 1, "See the log: " + Log.Path);
            Log.Write("installed " + FileVersionInfo.GetVersionInfo(newExe).ProductVersion);
        }

        // ---- remove ---------------------------------------------------------------------------------
        public int Uninstall()
        {
            Inst = Installed.Detect(DefaultDir);
            if (!Inst.Found || string.IsNullOrEmpty(Inst.Code))
            {
                Log.Write("uninstall: nothing to remove");
                return 2;
            }
            CloseApp();
            int code = RunMsiexec("/x " + Inst.Code + " /qn /norestart /l*v \"" + Path.Combine(Path.GetTempPath(), "Boundless-msi-remove-" + Stamp + ".log") + "\"", null);
            Log.Write("uninstall exit " + code);
            return Good(code) || code == 1605 ? 0 : 1;
        }

        public void Launch()
        {
            string exe = Path.Combine(InstallDir, "Reader.exe");
            try { Process.Start(new ProcessStartInfo(exe) { WorkingDirectory = InstallDir, UseShellExecute = true }); Log.Write("launched " + exe); }
            catch (Exception e) { Log.Write("could not launch " + exe + ": " + e.Message); }
        }

        public string Describe()
        {
            var sb = new StringBuilder();
            sb.AppendLine("Boundless Setup " + Const.Version);
            sb.AppendLine("installed: " + (Inst.Found ? InstLabel + " (product " + Inst.Version + (Inst.Code != null ? ", code " + Inst.Code : "") + (Inst.Legacy ? ", older Flutter app" : "") + ")" : "not installed"));
            sb.AppendLine("install folder: " + InstallDir);
            sb.AppendLine("latest: " + Latest.Version + " (build " + Latest.Build + ", " + Latest.AssetName + ", " + Fmt.Size(Latest.Size) + ", from " + Latest.Source + ")");
            sb.AppendLine("relation: " + Rel.ToString().ToLowerInvariant() + " (" + (Rel == Relation.Fresh ? "fresh install" : Rel == Relation.Update ? "update available" : Rel == Relation.Same ? "up to date" : "installed build is newer than the release") + ")");
            sb.AppendLine("this PC: " + Req.Summary());
            if (!string.IsNullOrEmpty(Note0)) sb.AppendLine("note: " + Note0);
            sb.AppendLine("log: " + Log.Path);
            return sb.ToString();
        }
    }
}
