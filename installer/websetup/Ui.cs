// Inkstone Setup: the window. One borderless window in the app's ink and seal look (Window.xaml): the drop mark, a serif headline,
// one big seal button, a thin progress line and a row of steps. All work happens on a worker thread; this file only draws what the
// engine reports.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Text;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Documents;
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Shell;

namespace Inkstone.Setup
{
    internal static class Pal
    {
        public static readonly Color Paper = Color.FromRgb(0xFB, 0xF6, 0xEA);
        public static readonly Color Bone = Color.FromRgb(0xEC, 0xE3, 0xD0);
        public static readonly Color Body = Color.FromRgb(0xB9, 0xB2, 0xA4);
        public static readonly Color Dim = Color.FromRgb(0x8D, 0x8A, 0x82);
        public static readonly Color Seal = Color.FromRgb(0xC8, 0x40, 0x2F);
        public static readonly Color SealHi = Color.FromRgb(0xD9, 0x50, 0x3F);
        public static readonly Color SealLo = Color.FromRgb(0xA9, 0x2E, 0x22);
        public static readonly Color Err = Color.FromRgb(0xEF, 0x8A, 0x74);

        public static SolidColorBrush Solid(Color c)
        {
            var b = new SolidColorBrush(c);
            b.Freeze();
            return b;
        }

        public static Color A(Color c, byte alpha)
        {
            return Color.FromArgb(alpha, c.R, c.G, c.B);
        }

        public static Brush SealLine()
        {
            var b = new LinearGradientBrush(SealLo, SealHi, 0);
            b.Freeze();
            return b;
        }
    }

    // One round marker of the steps: a hairline ring while waiting, a seal arc and dot while it works, a seal disc with a check when done.
    internal sealed class StageIcon : Canvas
    {
        private readonly bool anim;
        private readonly Ellipse ring = new Ellipse { Width = 19, Height = 19, StrokeThickness = 1.4 };
        private readonly Ellipse disc = new Ellipse { Width = 19, Height = 19, Opacity = 0, RenderTransformOrigin = new Point(0.5, 0.5) };
        private readonly Ellipse dot = new Ellipse { Width = 7, Height = 7, Opacity = 0 };
        private readonly System.Windows.Shapes.Path arc = new System.Windows.Shapes.Path { StrokeThickness = 2.2, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, Opacity = 0 };
        private readonly System.Windows.Shapes.Path check = new System.Windows.Shapes.Path { StrokeThickness = 2.0, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round, Opacity = 0 };
        private readonly System.Windows.Shapes.Path cross = new System.Windows.Shapes.Path { StrokeThickness = 2.0, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, Opacity = 0 };
        private readonly RotateTransform rot = new RotateTransform(0, 12, 12);
        private readonly ScaleTransform discScale = new ScaleTransform(1, 1);
        private StageState state = (StageState)(-1);

        public StageIcon(bool animate)
        {
            anim = animate;
            Width = 24;
            Height = 24;
            SetLeft(ring, 2.5); SetTop(ring, 2.5);
            SetLeft(disc, 2.5); SetTop(disc, 2.5);
            SetLeft(dot, 8.5); SetTop(dot, 8.5);
            disc.Fill = Pal.SealLine();
            disc.RenderTransform = discScale;
            dot.Fill = Pal.Solid(Pal.SealHi);
            arc.Data = Geometry.Parse("M12,2.5 A9.5,9.5 0 0 1 20.2,16.75");
            arc.Stroke = Pal.Solid(Pal.SealHi);
            arc.RenderTransform = rot;
            check.Data = Geometry.Parse("M7.6,12.3 L10.7,15.4 L16.6,8.9");
            check.Stroke = Pal.Solid(Pal.Paper);
            cross.Data = Geometry.Parse("M8.3,8.3 L15.7,15.7 M15.7,8.3 L8.3,15.7");
            cross.Stroke = Pal.Solid(Pal.Err);
            Children.Add(ring); Children.Add(disc); Children.Add(dot); Children.Add(arc); Children.Add(check); Children.Add(cross);
            Set(StageState.Pending);
        }

        public void Set(StageState s)
        {
            if (s == state) return;
            StageState prev = state;
            state = s;
            rot.BeginAnimation(RotateTransform.AngleProperty, null);
            check.BeginAnimation(Shape.StrokeDashOffsetProperty, null);
            cross.BeginAnimation(Shape.StrokeDashOffsetProperty, null);
            check.StrokeDashArray = null;
            cross.StrokeDashArray = null;
            ring.Opacity = 1; arc.Opacity = 0; disc.Opacity = 0; dot.Opacity = 0; check.Opacity = 0; cross.Opacity = 0;
            switch (s)
            {
                case StageState.Pending:
                    ring.Stroke = Pal.Solid(Pal.A(Pal.Bone, 0x40));
                    break;
                case StageState.Active:
                    ring.Stroke = Pal.Solid(Pal.A(Pal.Bone, 0x29));
                    arc.Opacity = 1; dot.Opacity = 1;
                    if (anim) rot.BeginAnimation(RotateTransform.AngleProperty, new DoubleAnimation(0, 360, TimeSpan.FromSeconds(1.2)) { RepeatBehavior = RepeatBehavior.Forever });
                    break;
                case StageState.Done:
                    ring.Opacity = 0; disc.Opacity = 1; check.Opacity = 1;
                    if (anim && prev != StageState.Done)
                    {
                        discScale.BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(0.8, 1, TimeSpan.FromMilliseconds(260)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
                        discScale.BeginAnimation(ScaleTransform.ScaleYProperty, new DoubleAnimation(0.8, 1, TimeSpan.FromMilliseconds(260)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
                        Draw(check, 7.4);
                    }
                    break;
                case StageState.Error:
                    ring.Stroke = Pal.Solid(Pal.Err); cross.Opacity = 1;
                    if (anim) Draw(cross, 8.0);
                    break;
            }
        }

        private static void Draw(System.Windows.Shapes.Path p, double len)
        {
            p.StrokeDashArray = new DoubleCollection { len, len };
            p.StrokeDashCap = PenLineCap.Round;
            var a = new DoubleAnimation(len, 0, TimeSpan.FromMilliseconds(380)) { BeginTime = TimeSpan.FromMilliseconds(120), EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } };
            a.Completed += (s, e) => { p.BeginAnimation(Shape.StrokeDashOffsetProperty, null); p.StrokeDashArray = null; };
            p.StrokeDashOffset = len;
            p.BeginAnimation(Shape.StrokeDashOffsetProperty, a);
        }
    }

    // The progress line: a thin seal line on a hairline track. Unknown progress is a calm segment that sweeps across.
    internal sealed class LineBar : Grid
    {
        private readonly bool anim;
        private readonly Border track = new Border { Height = 4, CornerRadius = new CornerRadius(2), VerticalAlignment = VerticalAlignment.Center, Background = Pal.Solid(Pal.A(Pal.Bone, 0x1F)) };
        private readonly Border fill = new Border { Height = 4, Width = 0, CornerRadius = new CornerRadius(2), HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Background = Pal.SealLine() };
        private readonly TranslateTransform shift = new TranslateTransform();
        private readonly ProgressBar peer = new ProgressBar { Minimum = 0, Maximum = 100, Opacity = 0.01, IsHitTestVisible = false, Focusable = false, Height = 2 };
        private double w;
        private double pct = -1;

        public LineBar(bool animate, string name)
        {
            anim = animate;
            Height = 14;
            ClipToBounds = true;
            AutomationProperties.SetName(peer, name);
            fill.RenderTransform = shift;
            Children.Add(track);
            Children.Add(fill);
            Children.Add(peer);
            peer.VerticalAlignment = VerticalAlignment.Bottom;
            SizeChanged += (s, e) => { w = ActualWidth; Apply(false); };
        }

        // p below 0: a sweeping segment. 0 to 1: fills to that share.
        public void SetProgress(double p)
        {
            pct = p;
            peer.IsIndeterminate = p < 0;
            peer.Value = p < 0 ? 0 : p * 100;
            Apply(true);
        }

        private void Apply(bool animate)
        {
            if (w < 10) return;
            double cur = fill.ActualWidth;
            fill.BeginAnimation(FrameworkElement.WidthProperty, null);
            fill.Width = cur;
            shift.BeginAnimation(TranslateTransform.XProperty, null);
            shift.X = 0;
            if (pct < 0)
            {
                double seg = w * 0.3;
                if (anim)
                {
                    fill.Opacity = 1;
                    fill.Width = seg;
                    shift.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(-seg, w, TimeSpan.FromSeconds(1.9)) { RepeatBehavior = RepeatBehavior.Forever, EasingFunction = new SineEase { EasingMode = EasingMode.EaseInOut } });
                }
                else
                {
                    fill.Opacity = 0.35;
                    fill.Width = w;
                }
                return;
            }
            fill.Opacity = 1;
            double target = Math.Max(0, Math.Min(1, pct)) * w;
            if (animate && anim)
                fill.BeginAnimation(FrameworkElement.WidthProperty, new DoubleAnimation(cur, target, TimeSpan.FromMilliseconds(320)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
            else
                fill.Width = target;
        }
    }

    internal sealed class Btn
    {
        public string Text;
        public bool Primary;
        public Action Click;
        public Btn(string text, bool primary, Action click) { Text = text; Primary = primary; Click = click; }
    }

    internal sealed class StageRow
    {
        public StageIcon Icon;
        public TextBlock Name;
        public string Detail = "";
    }

    internal sealed class UiReporter : IReporter
    {
        private readonly SetupWindow w;
        public UiReporter(SetupWindow window) { w = window; }
        public void Stage(int index, StageState state, string detail) { w.Post(() => w.OnStage(index, state, detail)); }
        public void Status(string text, string right, StatusKind kind) { w.Post(() => w.OnStatus(text, right, kind)); }
        public void Progress(double pct) { w.Post(() => w.OnProgress(pct)); }
        public void Note(string text) { w.Post(() => w.OnNote(text)); }
    }

    internal sealed class SetupWindow
    {
        private const double DesignW = 760, DesignH = 520;
        private readonly Options opt;
        private Engine eng;
        private Window win;
        private readonly bool anim;
        private readonly StageRow[] rows = new StageRow[6];
        private readonly Rectangle[] links = new Rectangle[5];
        private LineBar workWave, welcomeWave;
        private bool working, userStarted, forceClose, autoNext;
        private int exitCode;
        private string noteText = "";

        private SetupWindow(Options o) { opt = o; anim = SystemParameters.ClientAreaAnimation && !o.NoMotion; }

        public static int Run(Options o)
        {
            var app = new Application { ShutdownMode = ShutdownMode.OnMainWindowClose };
            var sw = new SetupWindow(o);
            sw.Build();
            app.DispatcherUnhandledException += (s, e) => { Log.Write("UI error: " + e.Exception); e.Handled = true; };
            app.Run(sw.win);
            return sw.exitCode;
        }

        public void Post(Action a)
        {
            if (win == null) return;
            win.Dispatcher.BeginInvoke(a);
        }

        private T F<T>(string name) where T : class
        {
            var found = win.FindName(name) as T;
            if (found == null) throw new InvalidOperationException("Window.xaml has no " + typeof(T).Name + " named " + name);
            return found;
        }

        // ---- build ------------------------------------------------------------------------------------
        private void Build()
        {
            using (var rs = Assembly.GetExecutingAssembly().GetManifestResourceStream("Window.xaml"))
            {
                if (rs == null) throw new InvalidOperationException("Window.xaml is not in the program");
                win = (Window)XamlReader.Load(rs);
            }
            var root = F<Grid>("Root");
            root.Resources["Serif"] = LoadFont("serif.ttf.deflate", "serif", "Instrument Serif", "Segoe UI Variable Display, Segoe UI");
            root.Resources["Body"] = LoadFont("inter.ttf.deflate", "inter", "Inter", "Segoe UI Variable Text, Segoe UI");
            root.Resources["BodySemi"] = LoadFont("inter-semibold.ttf.deflate", "inter-semibold", "Inter", "Segoe UI Semibold, Segoe UI");
            root.SetResourceReference(TextElement.FontFamilyProperty, "Body");
            eng = new Engine(opt, new UiReporter(this));

            var wa = SystemParameters.WorkArea;
            var fit = System.Text.RegularExpressions.Regex.Match(opt.Fit ?? "", @"^(\d+)x(\d+)$");
            if (fit.Success) wa = new Rect(0, 0, double.Parse(fit.Groups[1].Value), double.Parse(fit.Groups[2].Value));
            double s = Math.Min(1.0, Math.Min((wa.Width - 16) / DesignW, (wa.Height - 16) / DesignH));
            win.Width = DesignW * s;
            win.Height = DesignH * s;
            win.Title = "Inkstone Setup";
            win.Opacity = anim ? 0 : 1;
            win.TaskbarItemInfo = new TaskbarItemInfo();

            var inner = F<Grid>("ShellInner");
            inner.SizeChanged += (a, b) => inner.Clip = new RectangleGeometry(new Rect(0, 0, inner.ActualWidth, inner.ActualHeight), 17, 17);
            F<Border>("Shell").MouseLeftButtonDown += (a, b) => { try { win.DragMove(); } catch { } };

            F<Button>("MinBtn").Click += (a, b) => win.WindowState = WindowState.Minimized;
            F<Button>("CloseBtn").Click += (a, b) => win.Close();
            F<Button>("DiscordLink").Click += (a, b) => OpenUrl(Const.Discord);

            BuildStages();
            workWave = new LineBar(anim, "Progress");
            F<Grid>("WaveHost").Children.Add(workWave);
            welcomeWave = new LineBar(anim, "Looking for the latest version");
            F<Grid>("WelcomeWaveHost").Children.Add(welcomeWave);
            welcomeWave.SetProgress(-1);
            workWave.SetProgress(-1);

            win.PreviewKeyDown += OnKey;
            win.Closing += OnClosing;
            win.Loaded += (a, b) =>
            {
                if (anim)
                {
                    win.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(320)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
                    var rise = F<TranslateTransform>("ShellRise");
                    rise.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(10, 0, TimeSpan.FromMilliseconds(520)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
                }
                Begin(opt.Auto);
            };
            Log.Write("window built, animations " + anim + ", scale " + s.ToString("0.00"));
        }

        // The app's own typefaces (Instrument Serif for headlines, Inter for text, both SIL Open Font License) ship compressed inside
        // this program and are unpacked to %TEMP% for WPF to load. Each face gets a folder of its own, so the regular and the semibold
        // Inter, which share a family name, never stand in for each other. Segoe UI stands in when anything fails.
        private static FontFamily LoadFont(string resource, string folder, string family, string fallback)
        {
            try
            {
                byte[] bytes;
                using (var rs = Assembly.GetExecutingAssembly().GetManifestResourceStream(resource))
                {
                    if (rs == null) throw new FileNotFoundException(resource);
                    using (var ds = new System.IO.Compression.DeflateStream(rs, System.IO.Compression.CompressionMode.Decompress))
                    using (var ms = new MemoryStream())
                    {
                        ds.CopyTo(ms);
                        bytes = ms.ToArray();
                    }
                }
                string dir = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "Inkstone-setup-fonts", folder);
                string file = System.IO.Path.Combine(dir, folder + ".ttf");
                if (!File.Exists(file) || new FileInfo(file).Length != bytes.Length)
                {
                    Directory.CreateDirectory(dir);
                    File.WriteAllBytes(file, bytes);
                }
                var ff = new FontFamily(new Uri(dir + "\\"), "./#" + family);
                if (ff.GetTypefaces().Count == 0) throw new InvalidDataException("no typeface in " + file);
                return ff;
            }
            catch (Exception e)
            {
                Log.Write("font " + resource + " not loaded: " + e.Message);
                return new FontFamily(fallback);
            }
        }

        // Small caps labels get their tracking from thin spaces; WPF text has no letter spacing.
        private static string Spaced(string s)
        {
            var sb = new StringBuilder();
            for (int i = 0; i < s.Length; i++)
            {
                if (i > 0) sb.Append('\u2009');
                sb.Append(s[i]);
            }
            return sb.ToString();
        }

        // The steps: six markers in a row, joined by hairlines that turn seal red as each step is done.
        private void BuildStages()
        {
            var grid = F<Grid>("Steps");
            var lines = new Canvas { IsHitTestVisible = false };
            Grid.SetColumnSpan(lines, 6);
            grid.Children.Add(lines);
            for (int i = 0; i < 6; i++)
            {
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
                var r = new StageRow { Icon = new StageIcon(anim) };
                r.Icon.HorizontalAlignment = HorizontalAlignment.Center;
                r.Name = new TextBlock { Text = Engine.StageNames[i], FontSize = 12, Foreground = Pal.Solid(Pal.Dim), HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 6, 0, 0) };
                var cell = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center };
                cell.Children.Add(r.Icon);
                cell.Children.Add(r.Name);
                Grid.SetColumn(cell, i);
                grid.Children.Add(cell);
                AutomationProperties.SetName(cell, Engine.StageNames[i] + ", waiting");
                rows[i] = r;
            }
            for (int i = 0; i < 5; i++)
            {
                links[i] = new Rectangle { Height = 1, Fill = Pal.Solid(Pal.A(Pal.Bone, 0x26)) };
                Canvas.SetTop(links[i], 11.5);
                lines.Children.Add(links[i]);
            }
            grid.SizeChanged += (a, b) =>
            {
                double cw = grid.ActualWidth / 6;
                for (int i = 0; i < 5; i++)
                {
                    double x1 = cw * (i + 0.5) + 17, x2 = cw * (i + 1.5) - 17;
                    Canvas.SetLeft(links[i], x1);
                    links[i].Width = Math.Max(0, x2 - x1);
                }
            };
        }

        // ---- reporting from the engine ----------------------------------------------------------------
        public void OnStage(int i, StageState s, string detail)
        {
            var r = rows[i];
            if (detail != null && (detail.Length > 0 || s == StageState.Active || s == StageState.Error)) r.Detail = detail;
            r.Icon.Set(s);
            r.Name.Foreground = Pal.Solid(s == StageState.Done ? Pal.Body : s == StageState.Active ? Pal.Paper : s == StageState.Error ? Pal.Err : Pal.Dim);
            if (i < 5) links[i].Fill = s == StageState.Done ? Pal.Solid(Pal.A(Pal.Seal, 0xB3)) : Pal.Solid(Pal.A(Pal.Bone, 0x26));
            if (s == StageState.Active || s == StageState.Error || (s == StageState.Done && i == 5)) F<TextBlock>("DetailText").Text = r.Detail;
            string word = s == StageState.Done ? "done" : s == StageState.Active ? "working" : s == StageState.Error ? "failed" : "waiting";
            var cell = r.Icon.Parent as UIElement;
            if (cell != null) AutomationProperties.SetName(cell, Engine.StageNames[i] + ", " + word + (string.IsNullOrEmpty(r.Detail) ? "" : ", " + r.Detail));
        }

        public void OnStatus(string text, string right, StatusKind kind)
        {
            var st = F<TextBlock>("StatusText");
            var rt = F<TextBlock>("RightText");
            if (st.Text != text)
            {
                st.Text = text;
                if (anim) st.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(0.2, 1, TimeSpan.FromMilliseconds(260)));
            }
            st.Foreground = Pal.Solid(kind == StatusKind.Error ? Pal.Err : Pal.Paper);
            rt.Text = right ?? "";
        }

        public void OnProgress(double pct)
        {
            workWave.SetProgress(pct);
            var ti = win.TaskbarItemInfo;
            if (ti == null) return;
            if (!working) { ti.ProgressState = TaskbarItemProgressState.None; return; }
            if (pct < 0) ti.ProgressState = TaskbarItemProgressState.Indeterminate;
            else { ti.ProgressState = TaskbarItemProgressState.Normal; ti.ProgressValue = pct; }
        }

        public void OnNote(string text)
        {
            noteText = text ?? "";
            F<TextBlock>("FootText").Text = noteText;
        }

        // ---- screens ----------------------------------------------------------------------------------
        private void Begin(bool auto)
        {
            autoNext = auto;
            ShowChecking();
            var e = eng;
            Worker(() =>
            {
                try
                {
                    e.Check();
                    Post(OnChecked);
                }
                catch (SetupException ex) { Post(() => OnFail(ex)); }
                catch (OperationCanceledException) { }
                catch (Exception ex)
                {
                    Log.Write("UNEXPECTED: " + ex);
                    Post(() => OnFail(new SetupException(0, "Something unexpected went wrong.", 1, ex.Message)));
                }
            });
        }

        private static void Worker(Action a)
        {
            var t = new System.Threading.Thread(() => a()) { IsBackground = true, Name = "setup-worker" };
            t.Start();
        }

        private void ShowChecking()
        {
            working = false;
            SetLinkVisible(false);
            SetPills();
            F<TextBlock>("WelcomeEyebrow").Text = Spaced("SETUP");
            F<TextBlock>("WelcomeTitle").Text = "Looking for the latest Inkstone";
            F<TextBlock>("WelcomeSub").Text = "Asking GitHub for the newest release.";
            F<TextBlock>("Footer").Text = "";
            F<FrameworkElement>("WelcomeWaveHost").Visibility = Visibility.Visible;
            welcomeWave.SetProgress(-1);
            ShowPanel("Welcome");
            SetButtons();
        }

        private void OnChecked()
        {
            if (autoNext && (eng.Rel == Relation.Fresh || eng.Rel == Relation.Update || opt.Reinstall))
            {
                BeginRun(eng.Rel == Relation.Same || eng.Rel == Relation.Newer);
                return;
            }
            ShowWelcome();
        }

        private void ShowWelcome()
        {
            string inst = eng.InstLabel;
            string latest = eng.Latest.Version;
            string eyebrow, title, sub;
            string size = Fmt.Size(eng.Latest.Size);
            string from = eng.UsedLocal ? "From " + eng.Latest.AssetName + ". " : "";
            string closing = eng.AppOpen ? "Inkstone is open, so it will be closed first. " : "";
            switch (eng.Rel)
            {
                case Relation.Update:
                    SetPills(Pill(inst, false), Arrow(), Pill(latest, true));
                    AutomationProperties.SetName(F<StackPanel>("Pills"), inst + " to " + latest);
                    eyebrow = "UPDATE";
                    title = "Inkstone " + latest + " is here";
                    sub = from + closing + "Your library and settings stay as they are. About " + size + ".";
                    break;
                case Relation.Same:
                    SetPills(Pill(inst, true));
                    eyebrow = "UP TO DATE";
                    title = "You have the latest Inkstone";
                    sub = "Reinstall repairs the program and keeps your library" + (eng.AppOpen ? ", closing Inkstone first." : ".");
                    break;
                case Relation.Newer:
                    SetPills(Pill(inst, true));
                    eyebrow = "INSTALLED";
                    title = "This PC is ahead of the release";
                    sub = "Installed " + inst + ", latest release " + latest + ". Reinstall puts the release back and keeps your library.";
                    break;
                default:
                    SetPills(Pill(latest, true));
                    eyebrow = "NEW INSTALL";
                    title = "Ready to install Inkstone";
                    sub = from + "About " + size + ". Installs for you only, with no administrator needed.";
                    break;
            }
            F<TextBlock>("WelcomeEyebrow").Text = Spaced(eyebrow);
            F<TextBlock>("WelcomeTitle").Text = title;
            F<TextBlock>("WelcomeSub").Text = sub;
            F<TextBlock>("Footer").Text = "Setup log: " + Fmt.ShortPath(Log.Path);
            F<FrameworkElement>("WelcomeWaveHost").Visibility = Visibility.Collapsed;
            ShowPanel("Welcome");
            if (eng.Rel == Relation.Same || eng.Rel == Relation.Newer)
                SetButtons(new Btn("Open Inkstone", true, LaunchAndClose), new Btn("Reinstall", false, () => BeginRun(true)));
            else
                SetButtons(new Btn(eng.Rel == Relation.Update ? "Update" : "Install", true, () => BeginRun(false)));
        }

        private void SetPills(params UIElement[] items)
        {
            var pills = F<StackPanel>("Pills");
            pills.Children.Clear();
            foreach (var i in items) pills.Children.Add(i);
            pills.Visibility = items.Length > 0 ? Visibility.Visible : Visibility.Collapsed;
        }

        private Border Pill(string text, bool strong)
        {
            var tb = new TextBlock { Text = text, FontSize = 14, Foreground = Pal.Solid(strong ? Pal.Paper : Pal.Body) };
            tb.SetResourceReference(TextBlock.FontFamilyProperty, "BodySemi");
            return new Border
            {
                Child = tb, CornerRadius = new CornerRadius(14), Padding = new Thickness(14, 4, 14, 5), Margin = new Thickness(0, 0, 8, 0),
                Background = strong ? Pal.Solid(Pal.A(Pal.Seal, 0x2E)) : Brushes.Transparent,
                BorderBrush = Pal.Solid(strong ? Pal.A(Pal.SealHi, 0x99) : Pal.A(Pal.Bone, 0x29)), BorderThickness = new Thickness(1),
            };
        }

        private static UIElement Arrow()
        {
            return new System.Windows.Shapes.Path
            {
                Data = Geometry.Parse("M0,6 L15,6 M10,1 L15,6 L10,11"), Stroke = Pal.Solid(Pal.Dim), StrokeThickness = 1.6,
                StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round,
                Width = 16, Height = 12, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 8, 0),
            };
        }

        // The work screen in its first state, before the engine reports anything.
        private void ShowWork(bool reinstall)
        {
            for (int i = 0; i < 6; i++) { rows[i].Detail = ""; OnStage(i, StageState.Pending, ""); }
            F<TextBlock>("WorkEyebrow").Text = Spaced(reinstall ? "REPAIRING" : eng.Rel == Relation.Update ? "UPDATING" : "INSTALLING");
            F<TextBlock>("DetailText").Text = "";
            F<TextBlock>("RightText").Text = "";
            F<TextBlock>("FootText").Text = "";
            F<TextBlock>("Footer").Text = "Setup log: " + Fmt.ShortPath(Log.Path);
            SetLinkVisible(false);
            F<FrameworkElement>("WaveHost").Visibility = Visibility.Visible;
            workWave.SetProgress(-1);
            ShowPanel("Work");
            SetButtons(new Btn("Cancel", false, AskStop));
        }

        private void BeginRun(bool reinstall)
        {
            working = true;
            userStarted = true;
            ShowWork(reinstall);
            var e = eng;
            Worker(() =>
            {
                try
                {
                    e.Run(reinstall);
                    Post(OnDone);
                }
                catch (SetupException ex) { Post(() => OnFail(ex)); }
                catch (OperationCanceledException)
                {
                    Post(() => { exitCode = 1; working = false; forceClose = true; win.Close(); });
                }
                catch (Exception ex)
                {
                    Log.Write("UNEXPECTED: " + ex);
                    Post(() => OnFail(new SetupException(e.CurStage, "Something unexpected went wrong.", 1, ex.Message)));
                }
            });
        }

        private void OnDone()
        {
            working = false;
            workWave.SetProgress(1);
            SetTaskbar(TaskbarItemProgressState.None);
            F<TextBlock>("WorkEyebrow").Text = Spaced("ALL SET");
            F<TextBlock>("RightText").Text = "";
            SetLinkVisible(true);
            if (!opt.NoLaunch && opt.Auto && !opt.Demo && !opt.VerifyOnly) eng.Launch();
            if (opt.VerifyOnly) SetButtons(new Btn("Close", true, () => win.Close()));
            else SetButtons(new Btn("Open Inkstone", true, LaunchAndClose), new Btn("Close", false, () => win.Close()));
        }

        private void OnFail(SetupException ex)
        {
            working = false;
            exitCode = ex.ExitCode;
            int st = Math.Max(0, Math.Min(5, ex.Stage));
            ShowPanel("Work");
            F<TextBlock>("WorkEyebrow").Text = Spaced("STOPPED");
            OnStage(st, StageState.Error, "Stopped here");
            OnStatus(ex.Headline, "", StatusKind.Error);
            F<FrameworkElement>("WaveHost").Visibility = Visibility.Collapsed;
            F<TextBlock>("FootText").Text = string.Join("\n", ex.Lines.Take(3));
            F<TextBlock>("Footer").Text = "Setup log: " + Fmt.ShortPath(Log.Path);
            SetLinkVisible(true);
            SetTaskbar(TaskbarItemProgressState.Error);
            SetButtons(new Btn("Try again", true, Retry), new Btn("Open log", false, OpenLog));
        }

        private void Retry()
        {
            eng = new Engine(opt, new UiReporter(this));
            exitCode = 0;
            SetTaskbar(TaskbarItemProgressState.None);
            Begin(userStarted);
        }

        private void LaunchAndClose()
        {
            if (!opt.Demo) eng.Launch();
            forceClose = true;
            win.Close();
        }

        private void OpenLog()
        {
            try { Process.Start(new ProcessStartInfo("notepad.exe", "\"" + Log.Path + "\"") { UseShellExecute = true }); } catch { }
        }

        private static void OpenUrl(string url)
        {
            try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); } catch { }
        }

        private void SetTaskbar(TaskbarItemProgressState s)
        {
            if (win.TaskbarItemInfo != null) win.TaskbarItemInfo.ProgressState = s;
        }

        private void SetLinkVisible(bool on)
        {
            F<Button>("DiscordLink").Visibility = on ? Visibility.Visible : Visibility.Collapsed;
        }

        private void ShowPanel(string name)
        {
            var welcome = F<FrameworkElement>("Welcome");
            var work = F<FrameworkElement>("Work");
            var show = name == "Welcome" ? welcome : work;
            var hide = name == "Welcome" ? work : welcome;
            hide.Visibility = Visibility.Collapsed;
            if (show.Visibility == Visibility.Visible) return;
            show.Visibility = Visibility.Visible;
            if (!anim) return;
            var tt = new TranslateTransform(0, 10);
            show.RenderTransform = tt;
            show.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(320)));
            tt.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(10, 0, TimeSpan.FromMilliseconds(420)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
        }

        private void SetButtons(params Btn[] list)
        {
            var host = F<StackPanel>("Buttons");
            host.Children.Clear();
            int k = 0;
            foreach (Btn b in list)
            {
                var button = new Button { Content = b.Text, Style = (Style)win.Resources[b.Primary ? "PrimaryBtn" : "QuietBtn"], IsDefault = b.Primary };
                AutomationProperties.SetName(button, b.Text);
                Action click = b.Click;
                button.Click += (s, e) => click();
                if (anim)
                {
                    button.Opacity = 0;
                    button.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(300)) { BeginTime = TimeSpan.FromMilliseconds(120 + 80 * k) });
                }
                if (b.Primary) button.Loaded += (s, e) => button.Focus();
                host.Children.Add(button);
                k++;
            }
        }

        // ---- close, escape and the stop question -------------------------------------------------------
        private void OnKey(object sender, KeyEventArgs e)
        {
            if (e.Key != Key.Escape) return;
            e.Handled = true;
            var ov = F<FrameworkElement>("Overlay");
            if (ov.Visibility == Visibility.Visible) { HideOverlay(); return; }
            if (working) AskStop();
            else win.Close();
        }

        private void OnClosing(object sender, System.ComponentModel.CancelEventArgs e)
        {
            if (working && !forceClose)
            {
                e.Cancel = true;
                AskStop();
            }
        }

        private void AskStop()
        {
            if (eng.Installing)
            {
                ShowOverlay("Almost there", "Windows is putting Inkstone in place. It takes under a minute and cannot be stopped safely.", new Btn("Keep going", true, HideOverlay));
                return;
            }
            ShowOverlay("Stop the setup?", "Nothing has been installed yet. Your current Inkstone and your library stay as they are.",
                new Btn("Keep going", true, HideOverlay), new Btn("Stop", false, () => { HideOverlay(); OnStatus("Stopping", "", StatusKind.Text); eng.Cancel = true; }));
        }

        private void ShowOverlay(string title, string text, params Btn[] buttons)
        {
            F<TextBlock>("OvTitle").Text = title;
            F<TextBlock>("OvText").Text = text;
            var host = F<StackPanel>("OvButtons");
            host.Children.Clear();
            foreach (Btn b in buttons)
            {
                var button = new Button { Content = b.Text, Style = (Style)win.Resources[b.Primary ? "PrimaryBtn" : "QuietBtn"], IsDefault = b.Primary };
                button.MinWidth = 130;
                button.Margin = new Thickness(12, 0, 0, 0);
                button.Height = 46;
                AutomationProperties.SetName(button, b.Text);
                Action click = b.Click;
                button.Click += (s, e) => click();
                if (b.Primary) button.Loaded += (s, e) => button.Focus();
                host.Children.Add(button);
            }
            var ov = F<FrameworkElement>("Overlay");
            ov.Visibility = Visibility.Visible;
            if (anim) ov.BeginAnimation(UIElement.OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(200)));
        }

        private void HideOverlay()
        {
            F<FrameworkElement>("Overlay").Visibility = Visibility.Collapsed;
        }

        // ---- self test --------------------------------------------------------------------------------
        // --selftest <folder>: builds the real window without showing it, walks it through every screen with made up values and saves a
        // picture of each as PNG. It proves Window.xaml loads and every named part is there, and gives CI something to look at.
        public static int SelfTest(Options o)
        {
            o.Demo = true;
            o.NoMotion = true;
            o.DemoSpeed = 0;
            var app = new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
            var sw = new SetupWindow(o);
            sw.Build();
            string dir = System.IO.Path.GetFullPath(o.SelfTest);
            Directory.CreateDirectory(dir);
            var root = (FrameworkElement)sw.win.Content;
            sw.win.Content = null;
            int n = 0;

            sw.ShowChecking();
            Shot(root, dir, ++n, "checking");

            foreach (string scene in new[] { "fresh", "update", "same" })
            {
                o.DemoScenario = scene;
                sw.eng = new Engine(o, new LogReporter());
                sw.eng.Check();
                sw.ShowWelcome();
                Shot(root, dir, ++n, scene);
            }

            o.DemoScenario = "update";
            sw.eng = new Engine(o, new LogReporter());
            sw.eng.Check();
            sw.working = true;
            sw.ShowWork(false);
            sw.OnStage(0, StageState.Done, "0.1.0 to 0.1.1");
            sw.OnStage(1, StageState.Active, "48.7 MB of 110.7 MB");
            sw.OnStatus("Downloading Inkstone 0.1.1", "44%   6.2 MB/s   0:10", StatusKind.Text);
            sw.OnProgress(0.44);
            Shot(root, dir, ++n, "download");

            for (int i = 1; i < 5; i++) sw.OnStage(i, StageState.Done, "");
            sw.OnStage(5, StageState.Done, "Ready");
            sw.OnStatus("Updated to Inkstone 0.1.1", "", StatusKind.Ok);
            sw.OnNote("Your library and settings live in %LOCALAPPDATA%\\Inkstone.");
            sw.OnProgress(1);
            sw.OnDone();
            Shot(root, dir, ++n, "done");

            sw.OnFail(new SetupException(4, "The installer could not finish.", 1, "Windows Installer hit a fatal error (1603).", "Close Inkstone and this window, then try again."));
            Shot(root, dir, ++n, "failed");

            sw.working = true;
            sw.AskStop();
            Shot(root, dir, ++n, "stop");

            ConsoleOut.Write("selftest: " + n + " screens in " + dir + "\r\n");
            Log.Write("selftest: " + n + " screens in " + dir);
            return 0;
        }

        private static void Shot(FrameworkElement root, string dir, int n, string name)
        {
            var size = new Size(DesignW, DesignH);
            for (int i = 0; i < 3; i++)
            {
                root.Measure(size);
                root.Arrange(new Rect(size));
                root.UpdateLayout();
            }
            var bmp = new RenderTargetBitmap((int)(DesignW * 1.5), (int)(DesignH * 1.5), 144, 144, PixelFormats.Pbgra32);
            bmp.Render(root);
            var enc = new PngBitmapEncoder();
            enc.Frames.Add(BitmapFrame.Create(bmp));
            using (var fs = File.Create(System.IO.Path.Combine(dir, n + "-" + name + ".png"))) enc.Save(fs);
        }
    }
}
