import 'dart:async';
import 'package:material_ui/material_ui.dart';
import 'core/theme/app_spacing.dart';
import 'core/theme/app_theme.dart';
import 'screens/home_screen.dart';
import 'screens/settings_screen.dart';
import 'services/overlay_bridge.dart';

void main() {
  runApp(const OverlayCaptureApp());
}

class OverlayCaptureApp extends StatefulWidget {
  const OverlayCaptureApp({super.key});

  @override
  State<OverlayCaptureApp> createState() => _OverlayCaptureAppState();
}

class _OverlayCaptureAppState extends State<OverlayCaptureApp> {
  ThemeMode _themeMode = ThemeMode.system;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Bakaal Capture',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light(),
      darkTheme: AppTheme.dark(),
      themeMode: _themeMode,
      home: HomeShell(
        themeMode: _themeMode,
        onThemeModeChanged: (mode) => setState(() => _themeMode = mode),
      ),
    );
  }
}

class HomeShell extends StatefulWidget {
  final ThemeMode themeMode;
  final ValueChanged<ThemeMode> onThemeModeChanged;

  const HomeShell({
    super.key,
    required this.themeMode,
    required this.onThemeModeChanged,
  });

  @override
  State<HomeShell> createState() => _HomeShellState();
}

class _HomeShellState extends State<HomeShell> with WidgetsBindingObserver {
  final OverlayBridge _bridge = OverlayBridge();
  StreamSubscription<OverlayStateEvent>? _eventSub;

  int _tabIndex = 0;
  bool _isOverlayRunning = false;
  bool _isLoading = false;
  bool _isTestingKey = false;

  PermissionStatus _permissions = const PermissionStatus(
    overlay: false,
    notification: false,
    batteryExempt: false,
  );

  int _iconSizeDp = 56;
  double _iconAlpha = 0.9;
  double _answerFontSize = 14.0;
  double _answerCardAlpha = 0.94;
  String _geminiApiKey = '';
  String _answerMode = 'concise';
  String _answerLanguage = 'English';

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _initBridge();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _eventSub?.cancel();
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _refreshStatus();
    }
  }

  Future<void> _initBridge() async {
    _eventSub = _bridge.events.listen((event) {
      if (!mounted) return;
      setState(() {
        _isOverlayRunning = event.isOverlayRunning;
      });

      if (event.event == 'error' && event.message != null) {
        _showSnack(event.message!);
      }
    }, onError: (_) {});

    await _refreshStatus();
  }

  Future<void> _refreshStatus() async {
    try {
      final perms = await _bridge.checkPermissions();
      final state = await _bridge.getState();
      final ai = await _bridge.getAiSettings();
      if (!mounted) return;
      setState(() {
        _permissions = perms;
        _isOverlayRunning = state.isOverlayRunning;
        _geminiApiKey = (ai['apiKey'] as String?) ?? '';
        _answerMode = (ai['answerMode'] as String?) ?? 'concise';
        _answerLanguage = (ai['answerLanguage'] as String?) ?? 'English';
        _answerFontSize = (ai['answerFontSize'] as num?)?.toDouble() ?? 14.0;
        _answerCardAlpha = (ai['answerCardAlpha'] as num?)?.toDouble() ?? 0.94;
      });
    } catch (_) {}
  }

  Future<void> _syncSettings() async {
    try {
      await _bridge.updateSettings(
        iconSizeDp: _iconSizeDp,
        iconAlpha: _iconAlpha,
        answerFontSize: _answerFontSize,
        answerCardAlpha: _answerCardAlpha,
      );
    } catch (_) {}
  }

  Future<void> _onStartOrStopPressed() async {
    if (_isLoading) return;
    setState(() => _isLoading = true);

    try {
      if (_isOverlayRunning) {
        await _bridge.stopOverlay();
        return;
      }

      if (!_permissions.overlay) {
        await _bridge.requestOverlayPermission();
        _showSnack('Please allow "Display over other apps" and return');
        return;
      }

      if (!_permissions.notification) {
        await _bridge.requestNotificationPermission();
      }

      final started = await _bridge.startOverlay(
        iconSizeDp: _iconSizeDp,
        iconAlpha: _iconAlpha,
      );

      if (!started) {
        _showSnack('Screen capture permission was not granted');
      }
    } catch (e) {
      _showSnack('An error occurred: $e');
    } finally {
      if (mounted) {
        setState(() => _isLoading = false);
      }
    }
  }

  Future<void> _handleTestApiKey(String key) async {
    if (_isTestingKey) return;
    setState(() => _isTestingKey = true);
    try {
      final res = await _bridge.testApiKey(key);
      _showSnack(res['message']?.toString() ?? 'Check complete');
    } catch (e) {
      _showSnack('Test failed: $e');
    } finally {
      if (mounted) setState(() => _isTestingKey = false);
    }
  }

  void _showSnack(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(
      context,
    ).showSnackBar(SnackBar(content: Text(message)));
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: Row(
          children: [
            Image.asset('assets/logo.png', width: 28, height: 28),
            const SizedBox(width: AppSpacing.sm),
            const Text('Bakaal Capture'),
          ],
        ),
        actions: [
          IconButton(
            icon: const Icon(Icons.refresh),
            tooltip: 'Refresh',
            onPressed: _refreshStatus,
          ),
        ],
      ),
      body: _tabIndex == 0
          ? HomeScreen(
              isOverlayRunning: _isOverlayRunning,
              isLoading: _isLoading,
              permissions: _permissions,
              onStartOrStop: _onStartOrStopPressed,
              onRequestOverlayPermission: () =>
                  _bridge.requestOverlayPermission(),
              onRequestNotificationPermission: () async {
                await _bridge.requestNotificationPermission();
                _refreshStatus();
              },
              onRequestBatteryExemption: () =>
                  _bridge.requestBatteryExemption(),
            )
          : SettingsScreen(
              iconSizeDp: _iconSizeDp,
              iconAlpha: _iconAlpha,
              answerFontSize: _answerFontSize,
              answerCardAlpha: _answerCardAlpha,
              themeMode: widget.themeMode,
              geminiApiKey: _geminiApiKey,
              answerMode: _answerMode,
              answerLanguage: _answerLanguage,
              isTestingKey: _isTestingKey,
              onIconSizeChanged: (val) {
                setState(() => _iconSizeDp = val);
                _syncSettings();
              },
              onIconAlphaChanged: (val) {
                setState(() => _iconAlpha = val);
                _syncSettings();
              },
              onAnswerFontSizeChanged: (val) {
                setState(() => _answerFontSize = val);
                _syncSettings();
              },
              onAnswerCardAlphaChanged: (val) {
                setState(() => _answerCardAlpha = val);
                _syncSettings();
              },
              onThemeModeChanged: widget.onThemeModeChanged,
              onGetAiStudioKey: () =>
                  _bridge.openUrl('https://aistudio.google.com/apikey'),
              onTestApiKey: _handleTestApiKey,
              onAiSettingsChanged: (apiKey, answerMode, answerLanguage) async {
                setState(() {
                  _geminiApiKey = apiKey;
                  _answerMode = answerMode;
                  _answerLanguage = answerLanguage;
                });
                try {
                  await _bridge.updateAiSettings(
                    apiKey: apiKey,
                    answerMode: answerMode,
                    answerLanguage: answerLanguage,
                  );
                } catch (_) {}
              },
            ),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _tabIndex,
        onDestinationSelected: (index) {
          setState(() => _tabIndex = index);
        },
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.home_outlined),
            selectedIcon: Icon(Icons.home),
            label: 'Home',
          ),
          NavigationDestination(
            icon: Icon(Icons.settings_outlined),
            selectedIcon: Icon(Icons.settings),
            label: 'Settings',
          ),
        ],
      ),
    );
  }
}
