import 'dart:async';
import 'package:material_ui/material_ui.dart';
import 'core/theme/app_spacing.dart';
import 'core/theme/app_theme.dart';
import 'screens/gallery_screen.dart';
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
  bool _isRecording = false;
  int _recordingSeconds = 0;
  bool _isLoading = false;

  PermissionStatus _permissions = const PermissionStatus(
    overlay: false,
    notification: false,
    audio: false,
    batteryExempt: false,
  );

  // Settings: "none" | "media" | "mic" | "media_mic"
  String _audioMode = 'media';
  int _iconSizeDp = 56;
  double _iconAlpha = 0.9;
  String _videoQuality = '1080p';
  String _aiProvider = 'local';
  String _localModelName = '';
  bool _isPickingModel = false;
  String _geminiApiKey = '';
  String _answerMode = 'concise';

  List<CapturedItem> _captures = [];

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
        _isRecording = event.isRecording;
        _recordingSeconds = event.recordingSeconds;
      });

      if (event.event == 'capture_saved') {
        _loadCaptures();
        _showSnack('Saved: ${event.captureName ?? ''}');
      } else if (event.event == 'error' && event.message != null) {
        _showSnack(event.message!);
      }
    }, onError: (_) {});

    await _refreshStatus();
  }

  Future<void> _refreshStatus() async {
    try {
      final perms = await _bridge.checkPermissions();
      final state = await _bridge.getState();
      final captures = await _bridge.listCaptures();
      final ai = await _bridge.getAiSettings();
      if (!mounted) return;
      setState(() {
        _permissions = perms;
        _isOverlayRunning = state.isOverlayRunning;
        _isRecording = state.isRecording;
        _recordingSeconds = state.recordingSeconds;
        _captures = captures;
        _aiProvider = ai['provider'] ?? 'local';
        _localModelName = ai['localModelName'] ?? '';
        _geminiApiKey = ai['apiKey'] ?? '';
        _answerMode = ai['answerMode'] ?? 'concise';
      });
    } catch (_) {}
  }

  Future<void> _loadCaptures() async {
    try {
      final captures = await _bridge.listCaptures();
      if (!mounted) return;
      setState(() => _captures = captures);
    } catch (_) {}
  }

  Future<void> _syncSettings() async {
    try {
      await _bridge.updateSettings(
        audioMode: _audioMode,
        iconSizeDp: _iconSizeDp,
        iconAlpha: _iconAlpha,
        videoQuality: _videoQuality,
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

      final needsMic = _audioMode == 'mic' || _audioMode == 'media_mic';
      if (needsMic && !_permissions.audio) {
        final granted = await _bridge.requestAudioPermission();
        if (!granted) {
          setState(() {
            _audioMode = _audioMode == 'media_mic' ? 'media' : 'none';
          });
        }
      }

      final started = await _bridge.startOverlay(
        audioMode: _audioMode,
        iconSizeDp: _iconSizeDp,
        iconAlpha: _iconAlpha,
        videoQuality: _videoQuality,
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

  void _showSnack(String message, {SnackBarAction? action}) {
    if (!mounted) return;
    ScaffoldMessenger.of(
      context,
    ).showSnackBar(SnackBar(content: Text(message), action: action));
  }

  Future<void> _handleAudioModeChanged(String value) async {
    setState(() => _audioMode = value);
    _syncSettings();

    if ((value == 'mic' || value == 'media_mic') && !_permissions.audio) {
      final granted = await _bridge.requestAudioPermission();
      if (!mounted) return;
      if (!granted) {
        _showSnack(
          'Microphone permission is required for Mic recording',
          action: SnackBarAction(
            label: 'Settings',
            onPressed: () => _bridge.openAppSettings(),
          ),
        );
      }
      _refreshStatus();
    }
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
      body: switch (_tabIndex) {
        0 => HomeScreen(
          isOverlayRunning: _isOverlayRunning,
          isRecording: _isRecording,
          recordingSeconds: _recordingSeconds,
          isLoading: _isLoading,
          permissions: _permissions,
          onStartOrStop: _onStartOrStopPressed,
          onRequestOverlayPermission: () =>
              _bridge.requestOverlayPermission(),
          onRequestNotificationPermission: () async {
            await _bridge.requestNotificationPermission();
            _refreshStatus();
          },
          onRequestAudioPermission: () async {
            final granted = await _bridge.requestAudioPermission();
            if (!granted) {
              await _bridge.openAppSettings();
            }
            _refreshStatus();
          },
          onRequestBatteryExemption: () => _bridge.requestBatteryExemption(),
        ),
        1 => GalleryScreen(
          captures: _captures,
          onOpen: (item) => _bridge.openCapture(item.uri, item.mimeType),
          onDelete: (item) async {
            final ok = await _bridge.deleteCapture(item.uri);
            if (ok) _loadCaptures();
          },
        ),
        _ => SettingsScreen(
          audioMode: _audioMode,
          videoQuality: _videoQuality,
          iconSizeDp: _iconSizeDp,
          iconAlpha: _iconAlpha,
          themeMode: widget.themeMode,
          aiProvider: _aiProvider,
          localModelName: _localModelName,
          isPickingModel: _isPickingModel,
          geminiApiKey: _geminiApiKey,
          answerMode: _answerMode,
          onAudioModeChanged: _handleAudioModeChanged,
          onVideoQualityChanged: (val) {
            setState(() => _videoQuality = val);
            _syncSettings();
          },
          onIconSizeChanged: (val) {
            setState(() => _iconSizeDp = val);
            _syncSettings();
          },
          onIconAlphaChanged: (val) {
            setState(() => _iconAlpha = val);
            _syncSettings();
          },
          onThemeModeChanged: widget.onThemeModeChanged,
          onGetAiStudioKey: () =>
              _bridge.openUrl('https://aistudio.google.com/apikey'),
          onDownloadLocalModel: () => _bridge.openUrl(
            'https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm',
          ),
          onPickLocalModel: () async {
            if (_isPickingModel) return;
            setState(() => _isPickingModel = true);
            try {
              final picked = await _bridge.pickLocalModel();
              if (!mounted) return;
              if (picked != null) {
                setState(() {
                  _aiProvider = 'local';
                  _localModelName = picked['localModelName'] ?? '';
                });
                _showSnack('Model loaded: $_localModelName');
              }
            } catch (e) {
              _showSnack('Failed to import model: $e');
            } finally {
              if (mounted) setState(() => _isPickingModel = false);
            }
          },
          onAiSettingsChanged: (provider, apiKey, answerMode) async {
            setState(() {
              _aiProvider = provider;
              _geminiApiKey = apiKey;
              _answerMode = answerMode;
            });
            try {
              await _bridge.updateAiSettings(
                provider: provider,
                apiKey: apiKey,
                answerMode: answerMode,
              );
            } catch (_) {}
          },
        ),
      },
      bottomNavigationBar: NavigationBar(
        selectedIndex: _tabIndex,
        onDestinationSelected: (index) {
          setState(() => _tabIndex = index);
          if (index == 1) _loadCaptures();
        },
        destinations: const [
          NavigationDestination(
            icon: Icon(Icons.layers_outlined),
            selectedIcon: Icon(Icons.layers),
            label: 'Home',
          ),
          NavigationDestination(
            icon: Icon(Icons.photo_library_outlined),
            selectedIcon: Icon(Icons.photo_library),
            label: 'Gallery',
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
