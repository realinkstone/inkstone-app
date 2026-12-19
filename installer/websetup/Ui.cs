// Reader web setup: the window. Flat Mint look: the app icon and wordmark, a stage list and a thin gold progress line. All work happens on a worker thread; this file only draws what the engine reports.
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
using System.Windows.Input;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using System.Windows.Shell;
using System.Windows.Threading;

namespace Boundless.Setup
{
    internal static class Pal
    {
        public static readonly Color Bg = Color.FromRgb(11, 11, 12);
        public static readonly Color Bone = Color.FromRgb(236, 231, 219);
        public static readonly Color Body = Color.FromRgb(183, 179, 169);
        public static readonly Color Dim = Color.FromRgb(141, 138, 130);
        public static readonly Color Gold = Color.FromRgb(217, 178, 90);
        public static readonly Color Ink = Color.FromRgb(11, 11, 12);
        public static readonly Color Err = Color.FromRgb(226, 115, 90);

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
    }

    // One round marker in the stage list: a hairline ring, a gold arc and dot while it works, a gold disc with a check when done.
    internal sealed class StageIcon : Canvas
    {
        private readonly bool anim;
        private readonly Ellipse ring = new Ellipse { Width = 19, Height = 19, StrokeThickness = 1.4 };
        private readonly Ellipse disc = new Ellipse { Width = 19, Height = 19, Opacity = 0, RenderTransformOrigin = new Point(0.5, 0.5) };
        private readonly Ellipse dot = new Ellipse { Width = 7, Height = 7, Opacity = 0 };
        private readonly System.Windows.Shapes.Path arc = new System.Windows.Shapes.Path { StrokeThickness = 2.2, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, Opacity = 0 };
        private readonly System.Windows.Shapes.Path check = new System.Windows.Shapes.Path { StrokeThickness = 2.2, StrokeStartLineCap = PenLineCap.Round, StrokeEndLineCap = PenLineCap.Round, StrokeLineJoin = PenLineJoin.Round, Opacity = 0 };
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
            disc.Fill = Pal.Solid(Pal.Gold);
            disc.RenderTransform = discScale;
            dot.Fill = Pal.Solid(Pal.Gold);
            arc.Data = Geometry.Parse("M12,2.5 A9.5,9.5 0 0 1 20.2,16.75");
            arc.Stroke = Pal.Solid(Pal.Gold);
            arc.RenderTransform = rot;
            check.Data = Geometry.Parse("M7.4,12.4 L10.7,15.7 L16.8,8.6");
            check.Stroke = Pal.Solid(Pal.Ink);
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
                    ring.Stroke = Pal.Solid(Pal.A(Pal.Bone, 0x47));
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

    // The progress line: a thin gold bar on a hairline track. Unknown progress is a calm gold segment that sweeps across.
    internal sealed class LineBar : Grid
    {
        private readonly bool anim;
        private readonly Border track = new Border { Height = 3, CornerRadius = new CornerRadius(1.5), VerticalAlignment = VerticalAlignment.Center, Background = Pal.Solid(Pal.A(Pal.Bone, 0x29)) };
        private readonly Border fill = new Border { Height = 3, Width = 0, CornerRadius = new CornerRadius(1.5), HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center, Background = Pal.Solid(Pal.Gold) };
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
        public TextBlock Name, Detail;
        public Grid Row;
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
        private const double DesignW = 792, DesignH = 552;
        private readonly Options opt;
        private Engine eng;
        private Window win;
        private readonly bool anim;
        private readonly StageRow[] rows = new StageRow[6];
        private LineBar workWave, welcomeWave;
        private bool working, userStarted, forceClose, autoNext;
        private int exitCode;
        private string noteText = "";
        private readonly string[] lastDetail = new string[6];
        private readonly StageState[] lastState = new StageState[6];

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
            return win.FindName(name) as T;
        }

        // ---- build ------------------------------------------------------------------------------------
        private void Build()
        {
            string xaml = Xaml.Text;
            win = (Window)XamlReader.Parse(xaml);
            win.Resources["Brico"] = LoadBrand();
            eng = new Engine(opt, new UiReporter(this));

            var wa = SystemParameters.WorkArea;
            var fit = System.Text.RegularExpressions.Regex.Match(opt.Fit ?? "", @"^(\d+)x(\d+)$");
            if (fit.Success) wa = new Rect(0, 0, double.Parse(fit.Groups[1].Value), double.Parse(fit.Groups[2].Value));
            double s = Math.Min(1.0, Math.Min((wa.Width - 16) / DesignW, (wa.Height - 16) / DesignH));
            win.Width = DesignW * s;
            win.Height = DesignH * s;
            win.Title = "Reader Setup";
            win.Opacity = anim ? 0 : 1;
            win.TaskbarItemInfo = new TaskbarItemInfo();

            var inner = F<Grid>("ShellInner");
            inner.SizeChanged += (a, b) => inner.Clip = new RectangleGeometry(new Rect(0, 0, inner.ActualWidth, inner.ActualHeight), 15, 15);
            F<Border>("Shell").MouseLeftButtonDown += (a, b) => { try { win.DragMove(); } catch { } };

            F<Button>("MinBtn").Click += (a, b) => win.WindowState = WindowState.Minimized;
            F<Button>("CloseBtn").Click += (a, b) => win.Close();
            F<Button>("DiscordLink").Click += (a, b) => OpenUrl(Const.Discord);

            BuildHeader();
            BuildStages();
            workWave = new LineBar(anim, "Progress");
            F<Grid>("WaveHost").Children.Add(workWave);
            welcomeWave = new LineBar(anim, "Looking for updates");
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

        private FontFamily LoadBrand()
        {
            try
            {
                string dir = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "Boundless-setup-font");
                string file = System.IO.Path.Combine(dir, "BricolageGrotesque-SemiBold.ttf");
                if (!File.Exists(file) || new FileInfo(file).Length < 50000)
                {
                    Directory.CreateDirectory(dir);
                    using (var rs = Assembly.GetExecutingAssembly().GetManifestResourceStream("bricolage.ttf.deflate"))
                    using (var ds = new System.IO.Compression.DeflateStream(rs, System.IO.Compression.CompressionMode.Decompress))
                    using (var fs = File.Create(file))
                    {
                        ds.CopyTo(fs);
                    }
                }
                return new FontFamily(new Uri("file:///" + dir.Replace('\\', '/') + "/"), "./#Bricolage Grotesque");
            }
            catch (Exception e)
            {
                Log.Write("brand font not loaded: " + e.Message);
                return new FontFamily("Segoe UI Variable Display, Segoe UI");
            }
        }

        private void BuildHeader()
        {
            try
            {
                var bi = new System.Windows.Media.Imaging.BitmapImage();
                using (var rs = Assembly.GetExecutingAssembly().GetManifestResourceStream("icon.png"))
                {
                    bi.BeginInit();
                    bi.CacheOption = System.Windows.Media.Imaging.BitmapCacheOption.OnLoad;
                    bi.StreamSource = rs;
                    bi.EndInit();
                }
                bi.Freeze();
                F<Image>("AppIcon").Source = bi;
            }
            catch (Exception e)
            {
                Log.Write("app icon not loaded: " + e.Message);
            }
            F<TextBlock>("WelcomeEyebrow").Text = Spaced("SETUP");
        }

        // Small caps labels get their tracking from thin spaces; WPF text has no letter spacing.
        private static string Spaced(string s)
        {
            var sb = new StringBuilder();
            for (int i = 0; i < s.Length; i++)
            {
                if (i > 0) sb.Append(' ');
                sb.Append(s[i]);
            }
            return sb.ToString();
        }

        private void BuildStages()
        {
            var panel = F<StackPanel>("Stages");
            for (int i = 0; i < 6; i++)
            {
                var r = new StageRow { Icon = new StageIcon(anim) };
                r.Row = new Grid { Height = 28 };
                r.Row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(34) });
                r.Row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(230) });
                r.Row.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
                r.Icon.VerticalAlignment = VerticalAlignment.Center;
                r.Icon.HorizontalAlignment = HorizontalAlignment.Left;
                r.Icon.Margin = new Thickness(-2, 0, 0, 0);
                r.Name = new TextBlock { Text = Spaced(Engine.StageNames[i].ToUpperInvariant()), FontFamily = new FontFamily("Consolas, Courier New"), FontSize = 12, VerticalAlignment = VerticalAlignment.Center, Foreground = Pal.Solid(Pal.Dim) };
                r.Detail = new TextBlock { FontSize = 13, VerticalAlignment = VerticalAlignment.Center, Foreground = Pal.Solid(Pal.Dim), TextTrimming = TextTrimming.CharacterEllipsis };
                Grid.SetColumn(r.Name, 1);
                Grid.SetColumn(r.Detail, 2);
                r.Row.Children.Add(r.Icon);
                r.Row.Children.Add(r.Name);
                r.Row.Children.Add(r.Detail);
                AutomationProperties.SetName(r.Name, Engine.StageNames[i] + ", waiting");
                panel.Children.Add(r.Row);
                rows[i] = r;
                lastState[i] = StageState.Pending;
            }
        }

        // ---- reporting from the engine ----------------------------------------------------------------
        public void OnStage(int i, StageState s, string detail)
        {
            var r = rows[i];
            lastState[i] = s;
            if (detail != null && (detail.Length > 0 || s == StageState.Active || s == StageState.Error)) { r.Detail.Text = detail; lastDetail[i] = detail; }
            r.Icon.Set(s);
            switch (s)
            {
                case StageState.Done: r.Name.Foreground = Pal.Solid(Pal.Body); r.Name.FontWeight = FontWeights.Normal; break;
                case StageState.Active: r.Name.Foreground = Pal.Solid(Pal.Bone); r.Name.FontWeight = FontWeights.Normal; break;
                case StageState.Error: r.Name.Foreground = Pal.Solid(Pal.Err); r.Name.FontWeight = FontWeights.Normal; break;
                default: r.Name.Foreground = Pal.Solid(Pal.Dim); r.Name.FontWeight = FontWeights.Normal; break;
            }
            string word = s == StageState.Done ? "done" : s == StageState.Active ? "working" : s == StageState.Error ? "failed" : "waiting";
            AutomationProperties.SetName(r.Name, Engine.StageNames[i] + ", " + word + (string.IsNullOrEmpty(r.Detail.Text) ? "" : ", " + r.Detail.Text));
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
            st.Foreground = Pal.Solid(kind == StatusKind.Error ? Pal.Err : kind == StatusKind.Ok ? Pal.Gold : Pal.Bone);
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
            F<StackPanel>("Pills").Children.Clear();
            F<TextBlock>("WelcomeTitle").Text = "Looking for the latest version";
            F<TextBlock>("WelcomeSub").Text = "Asking GitHub what is new";
            F<TextBlock>("Footer").Text = "";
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
            var pills = F<StackPanel>("Pills");
            pills.Children.Clear();
            string inst = eng.InstLabel;
            string latest = eng.Latest.Version;
            string title, sub;
            string size = Fmt.Size(eng.Latest.Size);
            string from = eng.UsedLocal ? "From " + eng.Latest.AssetName + ". " : "";
            bool open = System.Diagnostics.Process.GetProcessesByName("Reader").Length + System.Diagnostics.Process.GetProcessesByName("Boundless").Length > 0;
            string saved = open ? "Reader is open, so it will be closed and your library saved first. " : "Your library and settings are saved first. ";
            switch (eng.Rel)
            {
                case Relation.Update:
                    pills.Children.Add(Pill(inst, false));
                    pills.Children.Add(Arrow());
                    pills.Children.Add(Pill(latest, true));
                    title = "Update to " + latest + " available";
                    sub = from + saved + "About " + size + ".";
                    AutomationProperties.SetName(pills, inst + " to " + latest);
                    break;
                case Relation.Same:
                    pills.Children.Add(Pill(inst, true));
                    title = inst + " is installed and up to date";
                    sub = open ? "Reinstall repairs the app, keeps your library and closes Reader first." : "Reinstall repairs the app and keeps your library.";
                    break;
                case Relation.Newer:
                    pills.Children.Add(Pill(inst, true));
                    title = "You have a newer build than the release";
                    sub = "Installed " + inst + ", latest release " + latest + ". Reinstall puts the release back and keeps your library.";
                    break;
                default:
                    pills.Children.Add(Pill(latest, true));
                    title = "Reader " + latest + " is ready to install";
                    sub = from + "Not installed on this PC yet. About " + size + ", installs for you only, no administrator needed.";
                    break;
            }
            F<TextBlock>("WelcomeTitle").Text = title;
            F<TextBlock>("WelcomeSub").Text = sub;
            F<TextBlock>("Footer").Text = "Setup log: " + Fmt.ShortPath(Log.Path);
            welcomeWave.SetProgress(-1);
            ShowPanel("Welcome");
            if (eng.Rel == Relation.Same || eng.Rel == Relation.Newer)
                SetButtons(new Btn("Launch Reader", true, LaunchAndClose), new Btn("Reinstall", false, () => BeginRun(true)));
            else
                SetButtons(new Btn(eng.Rel == Relation.Update ? "Update" : "Install", true, () => BeginRun(false)));
        }

        private Border Pill(string text, bool strong)
        {
            var tb = new TextBlock { Text = text, FontSize = 14, FontWeight = FontWeights.SemiBold, Foreground = Pal.Solid(strong ? Pal.Gold : Pal.Body) };
            tb.SetResourceReference(TextBlock.FontFamilyProperty, "Brico");
            return new Border
            {
                Child = tb, CornerRadius = new CornerRadius(14), Padding = new Thickness(14, 4, 14, 5), Margin = new Thickness(0, 0, 8, 0),
                Background = Brushes.Transparent,
                BorderBrush = Pal.Solid(strong ? Pal.A(Pal.Gold, 0x8C) : Pal.A(Pal.Bone, 0x29)), BorderThickness = new Thickness(1),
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

        private void BeginRun(bool reinstall)
        {
            working = true;
            userStarted = true;
            for (int i = 0; i < 6; i++) { OnStage(i, StageState.Pending, ""); rows[i].Detail.Text = ""; }
            F<TextBlock>("FootText").Text = "";
            F<TextBlock>("Footer").Text = "Setup log: " + Fmt.ShortPath(Log.Path);
            SetLinkVisible(false);
            F<FrameworkElement>("WaveHost").Visibility = Visibility.Visible;
            workWave.SetProgress(-1);
            ShowPanel("Work");
            SetButtons(new Btn("Cancel", false, AskStop));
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
            if (!opt.NoLaunch && opt.Auto && !opt.Demo && !opt.VerifyOnly) eng.Launch();
            SetButtons(new Btn("Launch Reader", true, LaunchAndClose), new Btn("Join the Discord", false, () => OpenUrl(Const.Discord)), new Btn("Close", false, () => win.Close()));
        }

        private void OnFail(SetupException ex)
        {
            working = false;
            exitCode = ex.ExitCode;
            int st = Math.Max(0, Math.Min(5, ex.Stage));
            ShowPanel("Work");
            OnStage(st, StageState.Error, "stopped");
            OnStatus(ex.Headline, "", StatusKind.Error);
            F<FrameworkElement>("WaveHost").Visibility = Visibility.Collapsed;
            var lines = new List<string>(ex.Lines);
            F<TextBlock>("FootText").Text = string.Join("\n", lines.Take(3));
            F<TextBlock>("Footer").Text = "Setup log: " + Fmt.ShortPath(Log.Path);
            SetLinkVisible(true);
            SetTaskbar(TaskbarItemProgressState.Error);
            SetButtons(new Btn("Retry", true, Retry), new Btn("Open log", false, OpenLog), new Btn("Close", false, () => win.Close()));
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
                var button = new Button { Content = b.Text, Style = (Style)win.Resources[b.Primary ? "PrimaryBtn" : "GlassBtn"], IsDefault = b.Primary };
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
                ShowOverlay("Almost there", "Windows is putting Reader in place. It takes under a minute and cannot be stopped safely.", new Btn("Keep going", true, HideOverlay));
                return;
            }
            ShowOverlay("Stop setting up Reader?", "Your current version stays as it is, and your library is untouched.",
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
                var button = new Button { Content = b.Text, Style = (Style)win.Resources[b.Primary ? "PrimaryBtn" : "GlassBtn"], IsDefault = b.Primary };
                button.MinWidth = 130;
                button.Margin = new Thickness(12, 0, 0, 0);
                button.Height = 44;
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
    }

    internal static class Xaml
    {
        private const string BtnTemplate = @"
<ControlTemplate TargetType='Button'>
  <Border x:Name='Bd' CornerRadius='22' BorderThickness='1' BorderBrush='@@BORDER@@' Background='@@BG@@'>
    <ContentPresenter HorizontalAlignment='Center' VerticalAlignment='Center' Margin='@@PAD@@' RecognizesAccessKey='False'/>
  </Border>
  <ControlTemplate.Triggers>
    <Trigger Property='IsMouseOver' Value='True'>
      <Setter TargetName='Bd' Property='Background' Value='@@HBG@@'/>
      <Setter TargetName='Bd' Property='BorderBrush' Value='@@HBORDER@@'/>
    </Trigger>
    <Trigger Property='IsPressed' Value='True'><Setter TargetName='Bd' Property='Opacity' Value='0.8'/></Trigger>
    <Trigger Property='IsEnabled' Value='False'><Setter TargetName='Bd' Property='Opacity' Value='0.45'/></Trigger>
  </ControlTemplate.Triggers>
</ControlTemplate>";

        private const string Focus = @"<Setter Property='FocusVisualStyle'><Setter.Value><Style><Setter Property='Control.Template'><Setter.Value><ControlTemplate><Border Margin='-4' CornerRadius='26' BorderBrush='#D9B25A' BorderThickness='2'/></ControlTemplate></Setter.Value></Setter></Style></Setter.Value></Setter>";

        private static string Template(string bg, string border, string hbg, string hborder, string pad)
        {
            return BtnTemplate.Replace("@@BG@@", bg).Replace("@@BORDER@@", border).Replace("@@HBG@@", hbg).Replace("@@HBORDER@@", hborder).Replace("@@PAD@@", pad);
        }

        public static string Text
        {
            get
            {
                string primary = Template("#D9B25A", "#D9B25A", "#E3BF6C", "#E3BF6C", "28,0");
                string outline = Template("Transparent", "#29ECE7DB", "#0FECE7DB", "#66ECE7DB", "24,0");
                return XamlHead + @"
<Window.Resources>
  <Style x:Key='PrimaryBtn' TargetType='Button'>
    <Setter Property='Foreground' Value='#0B0B0C'/><Setter Property='FontSize' Value='15'/><Setter Property='FontWeight' Value='SemiBold'/>
    <Setter Property='FontFamily' Value='{DynamicResource Brico}'/><Setter Property='Cursor' Value='Hand'/>
    <Setter Property='Height' Value='44'/><Setter Property='MinWidth' Value='170'/><Setter Property='Margin' Value='0,0,12,0'/>
    " + Focus + @"
    <Setter Property='Template'><Setter.Value>" + primary + @"</Setter.Value></Setter>
  </Style>
  <Style x:Key='GlassBtn' TargetType='Button'>
    <Setter Property='Foreground' Value='#ECE7DB'/><Setter Property='FontSize' Value='15'/><Setter Property='FontWeight' Value='SemiBold'/>
    <Setter Property='FontFamily' Value='{DynamicResource Brico}'/><Setter Property='Cursor' Value='Hand'/>
    <Setter Property='Height' Value='44'/><Setter Property='MinWidth' Value='120'/><Setter Property='Margin' Value='0,0,12,0'/>
    " + Focus + @"
    <Setter Property='Template'><Setter.Value>" + outline + @"</Setter.Value></Setter>
  </Style>
  <Style x:Key='IconBtn' TargetType='Button'>
    <Setter Property='Width' Value='34'/><Setter Property='Height' Value='34'/><Setter Property='Margin' Value='6,0,0,0'/><Setter Property='Cursor' Value='Hand'/>
    <Setter Property='FocusVisualStyle'><Setter.Value><Style><Setter Property='Control.Template'><Setter.Value><ControlTemplate><Border Margin='-3' CornerRadius='20' BorderBrush='#D9B25A' BorderThickness='2'/></ControlTemplate></Setter.Value></Setter></Style></Setter.Value></Setter>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='Button'>
      <Border x:Name='Bg' CornerRadius='17' Background='Transparent' BorderBrush='#29ECE7DB' BorderThickness='1'><ContentPresenter HorizontalAlignment='Center' VerticalAlignment='Center'/></Border>
      <ControlTemplate.Triggers>
        <Trigger Property='IsMouseOver' Value='True'><Setter TargetName='Bg' Property='Background' Value='#14ECE7DB'/></Trigger>
        <Trigger Property='IsPressed' Value='True'><Setter TargetName='Bg' Property='Opacity' Value='0.65'/></Trigger>
      </ControlTemplate.Triggers>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style x:Key='LinkBtn' TargetType='Button'>
    <Setter Property='Cursor' Value='Hand'/><Setter Property='Foreground' Value='#D9B25A'/><Setter Property='FontSize' Value='12.5'/>
    <Setter Property='FocusVisualStyle'><Setter.Value><Style><Setter Property='Control.Template'><Setter.Value><ControlTemplate><Border Margin='-2' CornerRadius='6' BorderBrush='#D9B25A' BorderThickness='2'/></ControlTemplate></Setter.Value></Setter></Style></Setter.Value></Setter>
    <Setter Property='Template'><Setter.Value><ControlTemplate TargetType='Button'>
      <TextBlock x:Name='T' Text='{TemplateBinding Content}' Foreground='{TemplateBinding Foreground}' TextDecorations='Underline'/>
      <ControlTemplate.Triggers><Trigger Property='IsMouseOver' Value='True'><Setter TargetName='T' Property='Foreground' Value='#ECE7DB'/></Trigger></ControlTemplate.Triggers>
    </ControlTemplate></Setter.Value></Setter>
  </Style>
  <Style x:Key='Eyebrow' TargetType='TextBlock'>
    <Setter Property='FontFamily' Value='Consolas, Courier New'/><Setter Property='FontSize' Value='11.5'/><Setter Property='Foreground' Value='#8D8A82'/>
  </Style>
</Window.Resources>
" + XamlBody;
            }
        }

        private const string XamlHead = @"<Window xmlns='http://schemas.microsoft.com/winfx/2006/xaml/presentation' xmlns:x='http://schemas.microsoft.com/winfx/2006/xaml'
  Title='Reader Setup' Width='792' Height='552' WindowStyle='None' AllowsTransparency='True' Background='Transparent'
  ResizeMode='CanMinimize' WindowStartupLocation='CenterScreen' UseLayoutRounding='True' SnapsToDevicePixels='True'
  FontFamily='Segoe UI Variable Text, Segoe UI' FontSize='14' Foreground='#ECE7DB'>";

        private const string XamlBody = @"
<Viewbox x:Name='Scaler' Stretch='Uniform'>
<Grid Width='792' Height='552'>
  <Border Margin='16' CornerRadius='16' Background='#000000' IsHitTestVisible='False'>
    <Border.Effect><DropShadowEffect BlurRadius='24' ShadowDepth='6' Opacity='0.5' Color='#000000'/></Border.Effect>
  </Border>
  <Border x:Name='Shell' Margin='16' CornerRadius='16' BorderThickness='1' BorderBrush='#29ECE7DB' Background='#0B0B0C' RenderTransformOrigin='0.5,0.5'>
    <Border.RenderTransform><TranslateTransform x:Name='ShellRise' X='0' Y='0'/></Border.RenderTransform>
    <Grid x:Name='ShellInner'>
      <Grid Margin='44,30,44,18'>
        <Grid.RowDefinitions><RowDefinition Height='Auto'/><RowDefinition Height='*'/><RowDefinition Height='Auto'/><RowDefinition Height='Auto'/></Grid.RowDefinitions>

        <StackPanel Grid.Row='0'>
          <StackPanel Orientation='Horizontal' Height='38'>
            <Image x:Name='AppIcon' Width='38' Height='38' RenderOptions.BitmapScalingMode='HighQuality' AutomationProperties.Name='Reader icon'/>
            <TextBlock Text='Reader' FontFamily='{DynamicResource Brico}' FontSize='24' FontWeight='SemiBold' VerticalAlignment='Center' Margin='12,0,0,2'/>
          </StackPanel>
          <Border Height='1' Background='#29ECE7DB' Margin='0,18,0,0'/>
        </StackPanel>

        <Grid Grid.Row='1' Margin='0,10,0,0'>
          <StackPanel x:Name='Welcome' VerticalAlignment='Center' HorizontalAlignment='Left'>
            <StackPanel Orientation='Horizontal' Margin='0,0,0,18'>
              <Ellipse Width='6' Height='6' Fill='#D9B25A' VerticalAlignment='Center' Margin='0,0,10,0'/>
              <TextBlock x:Name='WelcomeEyebrow' Style='{StaticResource Eyebrow}'/>
            </StackPanel>
            <TextBlock x:Name='WelcomeTitle' FontFamily='{DynamicResource Brico}' FontSize='33' FontWeight='SemiBold' TextWrapping='Wrap' MaxWidth='660' Foreground='#ECE7DB' AutomationProperties.LiveSetting='Polite'/>
            <StackPanel x:Name='Pills' Orientation='Horizontal' HorizontalAlignment='Left' Margin='0,16,0,0'/>
            <TextBlock x:Name='WelcomeSub' FontSize='14.5' Foreground='#B7B3A9' TextWrapping='Wrap' MaxWidth='600' Margin='0,16,0,0' HorizontalAlignment='Left'/>
            <Grid x:Name='WelcomeWaveHost' Width='360' Height='14' Margin='0,22,0,0' HorizontalAlignment='Left'/>
          </StackPanel>
          <Grid x:Name='Work' Visibility='Collapsed' VerticalAlignment='Center'>
            <Grid.RowDefinitions><RowDefinition Height='Auto'/><RowDefinition Height='Auto'/><RowDefinition Height='Auto'/><RowDefinition Height='Auto'/></Grid.RowDefinitions>
            <StackPanel x:Name='Stages' Grid.Row='0'/>
            <Grid Grid.Row='1' Margin='0,16,0,0'>
              <TextBlock x:Name='StatusText' FontFamily='{DynamicResource Brico}' FontSize='18' FontWeight='SemiBold' Foreground='#ECE7DB' TextTrimming='CharacterEllipsis' Margin='0,0,200,0' AutomationProperties.LiveSetting='Polite'/>
              <TextBlock x:Name='RightText' HorizontalAlignment='Right' FontFamily='Consolas, Courier New' FontSize='12' Foreground='#8D8A82' VerticalAlignment='Center'/>
            </Grid>
            <Grid x:Name='WaveHost' Grid.Row='2' Margin='0,6,0,0'/>
            <TextBlock x:Name='FootText' Grid.Row='3' FontSize='13' Foreground='#B7B3A9' TextWrapping='Wrap' Margin='0,6,0,0' MaxHeight='60'/>
          </Grid>
        </Grid>

        <StackPanel Grid.Row='2' x:Name='Buttons' Orientation='Horizontal' HorizontalAlignment='Left' Margin='0,8,0,0' MinHeight='44'/>
        <Grid Grid.Row='3' Margin='0,16,0,0' MinHeight='18'>
          <Border Height='1' Background='#29ECE7DB' VerticalAlignment='Top'/>
          <Grid Margin='0,12,0,0'>
            <Grid.ColumnDefinitions><ColumnDefinition Width='*'/><ColumnDefinition Width='Auto'/></Grid.ColumnDefinitions>
            <TextBlock x:Name='Footer' FontFamily='Consolas, Courier New' FontSize='11.5' Foreground='#8D8A82' TextTrimming='CharacterEllipsis'/>
            <Button x:Name='DiscordLink' Grid.Column='1' Style='{StaticResource LinkBtn}' Content='Join the Discord for help' Visibility='Collapsed' Margin='14,0,0,0' AutomationProperties.Name='Join the Discord for help'/>
          </Grid>
        </Grid>
      </Grid>

      <StackPanel Orientation='Horizontal' HorizontalAlignment='Right' VerticalAlignment='Top' Margin='0,28,32,0'>
        <Button x:Name='MinBtn' Style='{StaticResource IconBtn}' AutomationProperties.Name='Minimize'>
          <Path Data='M0,0 L11,0' Stroke='#B7B3A9' StrokeThickness='1.6' StrokeStartLineCap='Round' StrokeEndLineCap='Round' Margin='0,8,0,0'/>
        </Button>
        <Button x:Name='CloseBtn' Style='{StaticResource IconBtn}' AutomationProperties.Name='Close'>
          <Path Data='M0,0 L10,10 M10,0 L0,10' Stroke='#B7B3A9' StrokeThickness='1.6' StrokeStartLineCap='Round' StrokeEndLineCap='Round'/>
        </Button>
      </StackPanel>

      <Grid x:Name='Overlay' Visibility='Collapsed' Background='#D10B0B0C' KeyboardNavigation.TabNavigation='Cycle' KeyboardNavigation.ControlTabNavigation='Cycle'>
        <Border Width='460' VerticalAlignment='Center' HorizontalAlignment='Center' CornerRadius='14' Padding='28,24,28,24' BorderThickness='1' BorderBrush='#29ECE7DB' Background='#141415'>
          <StackPanel>
            <TextBlock x:Name='OvTitle' FontFamily='{DynamicResource Brico}' FontSize='22' FontWeight='SemiBold' Foreground='#ECE7DB'/>
            <TextBlock x:Name='OvText' TextWrapping='Wrap' Foreground='#B7B3A9' Margin='0,10,0,22'/>
            <StackPanel x:Name='OvButtons' Orientation='Horizontal' HorizontalAlignment='Right'/>
          </StackPanel>
        </Border>
      </Grid>
    </Grid>
  </Border>
</Grid>
</Viewbox>
</Window>";
    }
}
