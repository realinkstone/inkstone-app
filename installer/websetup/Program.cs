// Inkstone Setup: entry point and the command line modes (--check, --uninstall, /S). The window is in Ui.cs.
using System;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Windows;
using Microsoft.Win32.SafeHandles;

namespace Inkstone.Setup
{
    internal static class ConsoleOut
    {
        [DllImport("kernel32.dll")] private static extern IntPtr GetStdHandle(int n);
        [DllImport("kernel32.dll")] private static extern bool AttachConsole(int pid);
        [DllImport("kernel32.dll")] private static extern bool SetStdHandle(int n, IntPtr h);
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern IntPtr CreateFile(string name, uint access, uint share, IntPtr sa, uint disp, uint flags, IntPtr template);

        private static TextWriter writer;

        // A window program has no console of its own. When started from one, write there; when output is redirected, write to that.
        public static void Write(string text)
        {
            try
            {
                if (writer == null)
                {
                    IntPtr h = GetStdHandle(-11);
                    if (h == IntPtr.Zero || h == new IntPtr(-1))
                    {
                        if (AttachConsole(-1))
                        {
                            IntPtr con = CreateFile("CONOUT$", 0xC0000000, 3, IntPtr.Zero, 3, 0, IntPtr.Zero);
                            if (con != new IntPtr(-1)) { SetStdHandle(-11, con); h = con; }
                        }
                    }
                    if (h == IntPtr.Zero || h == new IntPtr(-1)) return;
                    writer = new StreamWriter(new FileStream(new SafeFileHandle(h, false), FileAccess.Write), new UTF8Encoding(false)) { AutoFlush = true };
                }
                writer.Write(text);
            }
            catch { }
        }
    }

    internal static class Program
    {
        private const string Usage =
            "Inkstone Setup\r\n\r\n" +
            "  Inkstone-Setup.exe [options]\r\n\r\n" +
            "  /S, --silent      no window; exit code 0 done, 1 failed, 2 up to date and nothing done, 3 no network\r\n" +
            "  --auto            start at once, without the first screen\r\n" +
            "  --check           print what is installed, the latest release and this PC, change nothing\r\n" +
            "  --reinstall       repair: remove and install the same version again (the library is kept)\r\n" +
            "  --uninstall       remove Inkstone (the library is kept)\r\n" +
            "  --dir <path>      install folder (default: the existing install, else %LOCALAPPDATA%\\Programs\\Inkstone)\r\n" +
            "  --msi <path>      install this file and skip the download (checked against a SHA256SUMS.txt beside it when there is one)\r\n" +
            "  --log <path>      log file (default: %TEMP%\\Inkstone-setup-<time>.log)\r\n" +
            "  --no-launch       do not start Inkstone at the end\r\n" +
            "  --verify-only     download the installer and check its SHA-256, then stop\r\n" +
            "  --demo            the whole window with made up steps, nothing is downloaded or changed\r\n" +
            "                    (--demo-fresh, --demo-same, --demo-fail, --demo-speed <factor> pick the scene)\r\n" +
            "  --licenses        print the licences of the fonts this program carries (Instrument Serif and Inter, SIL OFL 1.1)\r\n";

        [STAThread]
        private static int Main(string[] args)
        {
            Options o = Options.Parse(args);
            Net.Init();
            Net.ProxyUrl = o.Proxy;
            string stamp = DateTime.Now.ToString("yyyyMMdd-HHmmss");
            Log.Init(string.IsNullOrWhiteSpace(o.LogPath) ? Path.Combine(Path.GetTempPath(), "Inkstone-setup-" + stamp + ".log") : o.LogPath);
            Log.Write("Inkstone Setup " + Const.Version + ", command line: " + string.Join(" ", args));
            foreach (string u in o.Unknown) Log.Write("ignored argument: " + u);
            AppDomain.CurrentDomain.UnhandledException += (s, e) => Log.Write("UNHANDLED: " + e.ExceptionObject);
            try
            {
                if (o.Help) { ConsoleOut.Write(Usage); return 0; }
                if (o.Licenses) { ConsoleOut.Write(Licenses()); return 0; }
                if (o.SelfTest != null) return SetupWindow.SelfTest(o);
                if (o.Check) return RunCheck(o);
                if (o.Uninstall) return RunUninstall(o);
                if (o.Silent) return RunSilent(o);
                bool created;
                using (var one = new System.Threading.Mutex(true, @"Local\InkstoneSetup", out created))
                {
                    if (!created && !o.Demo) { Log.Write("another setup window is already open"); return 0; }
                    return SetupWindow.Run(o);
                }
            }
            catch (Exception e)
            {
                Log.Write("FATAL: " + e);
                if (o.SelfTest != null) { ConsoleOut.Write("selftest failed: " + e + "\r\n"); return 1; }
                if (!o.Silent) { try { MessageBox.Show("Inkstone Setup could not start.\n\n" + e.Message + "\n\nLog: " + Log.Path, "Inkstone Setup", MessageBoxButton.OK, MessageBoxImage.Error); } catch { } }
                return 1;
            }
        }

        private static string Licenses()
        {
            var sb = new StringBuilder();
            foreach (string name in new[] { "InstrumentSerif-OFL.txt", "Inter-OFL.txt" })
            {
                using (var rs = Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
                {
                    if (rs == null) continue;
                    using (var sr = new StreamReader(rs, Encoding.UTF8)) sb.Append("== " + name + "\r\n\r\n" + sr.ReadToEnd() + "\r\n\r\n");
                }
            }
            return sb.ToString();
        }

        private static int RunCheck(Options o)
        {
            var eng = new Engine(o, new LogReporter());
            try
            {
                eng.Check();
                string text = eng.Describe();
                Log.Write("--check\r\n" + text);
                ConsoleOut.Write(text);
                return 0;
            }
            catch (SetupException e)
            {
                Log.Write("FAILED: " + e.Headline + " " + string.Join(" | ", e.Lines));
                ConsoleOut.Write("error: " + e.Headline + "\r\n" + string.Join("\r\n", e.Lines) + "\r\n");
                return e.ExitCode;
            }
        }

        private static int RunSilent(Options o)
        {
            var eng = new Engine(o, new LogReporter());
            try
            {
                eng.Check();
                bool again = eng.Rel == Relation.Same || eng.Rel == Relation.Newer;
                if (again && !o.Reinstall && !o.VerifyOnly)
                {
                    Log.Write("already up to date, nothing to do");
                    return 2;
                }
                eng.Run(o.Reinstall && again);
                if (!o.NoLaunch && Environment.UserInteractive && !o.Demo && !o.VerifyOnly) eng.Launch();
                Log.Write("done");
                return 0;
            }
            catch (SetupException e)
            {
                Log.Write("FAILED: " + e.Headline + " " + string.Join(" | ", e.Lines));
                ConsoleOut.Write("error: " + e.Headline + "\r\n" + string.Join("\r\n", e.Lines) + "\r\n");
                return e.ExitCode;
            }
            catch (OperationCanceledException) { return 1; }
            catch (Exception e)
            {
                Log.Write("UNEXPECTED: " + e);
                return 1;
            }
        }

        private static int RunUninstall(Options o)
        {
            var eng = new Engine(o, new LogReporter());
            if (!o.Silent)
            {
                var ask = MessageBox.Show("Remove Inkstone from this PC?\n\nYour library and settings stay in " + Fmt.ShortPath(eng.DataDir) + ".", "Inkstone Setup",
                    MessageBoxButton.YesNo, MessageBoxImage.Question);
                if (ask != MessageBoxResult.Yes) return 0;
            }
            int code;
            try { code = eng.Uninstall(); }
            catch (Exception e) { Log.Write("UNEXPECTED: " + e); code = 1; }
            if (!o.Silent)
            {
                string msg = code == 0 ? "Inkstone was removed. Your library and settings were kept."
                    : code == 2 ? "Inkstone is not installed on this PC."
                    : "Inkstone could not be removed.\n\nLog: " + Log.Path;
                MessageBox.Show(msg, "Inkstone Setup", MessageBoxButton.OK, code == 1 ? MessageBoxImage.Error : MessageBoxImage.Information);
            }
            return code;
        }
    }
}
