import 'package:material_ui/material_ui.dart';
import '../core/theme/app_spacing.dart';

/// Material 3 Settings screen for Appearance, AI Answers, Floating Icon, and Answer Card options.
class SettingsScreen extends StatefulWidget {
  final int iconSizeDp;
  final double iconAlpha;
  final double answerFontSize;
  final double answerCardAlpha;
  final ThemeMode themeMode;
  final String geminiApiKey;
  final String answerMode;
  final String answerLanguage;
  final bool isTestingKey;
  final ValueChanged<int> onIconSizeChanged;
  final ValueChanged<double> onIconAlphaChanged;
  final ValueChanged<double> onAnswerFontSizeChanged;
  final ValueChanged<double> onAnswerCardAlphaChanged;
  final ValueChanged<ThemeMode> onThemeModeChanged;
  final VoidCallback onGetAiStudioKey;
  final ValueChanged<String> onTestApiKey;
  final void Function(String apiKey, String answerMode, String answerLanguage)
  onAiSettingsChanged;

  const SettingsScreen({
    super.key,
    required this.iconSizeDp,
    required this.iconAlpha,
    required this.answerFontSize,
    required this.answerCardAlpha,
    required this.themeMode,
    required this.geminiApiKey,
    required this.answerMode,
    required this.answerLanguage,
    required this.isTestingKey,
    required this.onIconSizeChanged,
    required this.onIconAlphaChanged,
    required this.onAnswerFontSizeChanged,
    required this.onAnswerCardAlphaChanged,
    required this.onThemeModeChanged,
    required this.onGetAiStudioKey,
    required this.onTestApiKey,
    required this.onAiSettingsChanged,
  });

  @override
  State<SettingsScreen> createState() => _SettingsScreenState();
}

class _SettingsScreenState extends State<SettingsScreen> {
  late final TextEditingController _apiKeyController;
  bool _obscureKey = true;

  @override
  void initState() {
    super.initState();
    _apiKeyController = TextEditingController(text: widget.geminiApiKey);
  }

  @override
  void didUpdateWidget(covariant SettingsScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.geminiApiKey != widget.geminiApiKey &&
        _apiKeyController.text != widget.geminiApiKey) {
      _apiKeyController.text = widget.geminiApiKey;
    }
  }

  @override
  void dispose() {
    _apiKeyController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    final textTheme = Theme.of(context).textTheme;

    return ListView(
      padding: const EdgeInsets.all(AppSpacing.md),
      children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.md),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Appearance',
                  style: textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  'Choose app theme mode',
                  style: textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: AppSpacing.md),
                SizedBox(
                  width: double.infinity,
                  child: SegmentedButton<ThemeMode>(
                    showSelectedIcon: false,
                    segments: const [
                      ButtonSegment(
                        value: ThemeMode.system,
                        icon: Icon(Icons.brightness_auto, size: 18),
                        label: Text('System'),
                      ),
                      ButtonSegment(
                        value: ThemeMode.light,
                        icon: Icon(Icons.light_mode, size: 18),
                        label: Text('Light'),
                      ),
                      ButtonSegment(
                        value: ThemeMode.dark,
                        icon: Icon(Icons.dark_mode, size: 18),
                        label: Text('Dark'),
                      ),
                    ],
                    selected: {widget.themeMode},
                    onSelectionChanged: (s) => widget.onThemeModeChanged(s.first),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.md),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'AI Answers',
                  style: textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: AppSpacing.xs),
                Text(
                  'Reads the question on screen and displays the answer in an overlay',
                  style: textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: AppSpacing.md),
                TextField(
                  controller: _apiKeyController,
                  obscureText: _obscureKey,
                  decoration: InputDecoration(
                    labelText: 'Google AI Studio API Key',
                    hintText: 'AIza...',
                    helperText: 'Create a free key in Google AI Studio',
                    border: const OutlineInputBorder(),
                    suffixIcon: IconButton(
                      icon: Icon(
                        _obscureKey ? Icons.visibility : Icons.visibility_off,
                      ),
                      onPressed: () =>
                          setState(() => _obscureKey = !_obscureKey),
                    ),
                  ),
                  onChanged: (val) => widget.onAiSettingsChanged(
                    val.trim(),
                    widget.answerMode,
                    widget.answerLanguage,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                Wrap(
                  spacing: AppSpacing.sm,
                  runSpacing: AppSpacing.sm,
                  children: [
                    OutlinedButton.icon(
                      onPressed: widget.onGetAiStudioKey,
                      icon: const Icon(Icons.open_in_new, size: 18),
                      label: const Text('Get Key'),
                    ),
                    FilledButton.tonalIcon(
                      onPressed: widget.isTestingKey
                          ? null
                          : () => widget.onTestApiKey(
                              _apiKeyController.text.trim(),
                            ),
                      icon: widget.isTestingKey
                          ? const SizedBox(
                              width: 16,
                              height: 16,
                              child: CircularProgressIndicator(strokeWidth: 2),
                            )
                          : const Icon(Icons.verified_outlined, size: 18),
                      label: Text(
                        widget.isTestingKey ? 'Testing...' : 'Test Key',
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: AppSpacing.md),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text('Response Mode', style: textTheme.bodyLarge),
                    SegmentedButton<String>(
                      showSelectedIcon: false,
                      segments: const [
                        ButtonSegment(value: 'concise', label: Text('Concise')),
                        ButtonSegment(
                          value: 'detailed',
                          label: Text('Detailed'),
                        ),
                      ],
                      selected: {widget.answerMode},
                      onSelectionChanged: (s) => widget.onAiSettingsChanged(
                        _apiKeyController.text.trim(),
                        s.first,
                        widget.answerLanguage,
                      ),
                    ),
                  ],
                ),
                const Divider(),
                Text(
                  'Answer Language',
                  style: textTheme.bodyMedium?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                SizedBox(
                  width: double.infinity,
                  child: SegmentedButton<String>(
                    showSelectedIcon: false,
                    segments: const [
                      ButtonSegment(value: 'English', label: Text('English')),
                      ButtonSegment(value: 'Somali', label: Text('Somali')),
                      ButtonSegment(value: 'Arabic', label: Text('Arabic')),
                    ],
                    selected: {widget.answerLanguage},
                    onSelectionChanged: (s) => widget.onAiSettingsChanged(
                      _apiKeyController.text.trim(),
                      widget.answerMode,
                      s.first,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: AppSpacing.md),
        Card(
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.md),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Floating Icon & Answer Card',
                  style: textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                Text(
                  'Icon Size: ${widget.iconSizeDp} dp',
                  style: textTheme.bodyMedium,
                ),
                Slider(
                  min: 28,
                  max: 72,
                  divisions: 11,
                  value: widget.iconSizeDp.toDouble().clamp(28, 72),
                  onChanged: (v) => widget.onIconSizeChanged(v.round()),
                ),
                Text(
                  'Icon Opacity: ${(widget.iconAlpha * 100).round()}%',
                  style: textTheme.bodyMedium,
                ),
                Slider(
                  min: 0.1,
                  max: 1.0,
                  divisions: 9,
                  value: widget.iconAlpha.clamp(0.1, 1.0),
                  onChanged: widget.onIconAlphaChanged,
                ),
                const Divider(),
                Text(
                  'Answer Text Size: ${widget.answerFontSize.round()} sp',
                  style: textTheme.bodyMedium,
                ),
                Slider(
                  min: 12,
                  max: 20,
                  divisions: 8,
                  value: widget.answerFontSize.clamp(12, 20),
                  onChanged: widget.onAnswerFontSizeChanged,
                ),
                Text(
                  'Answer Card Opacity: ${(widget.answerCardAlpha * 100).round()}%',
                  style: textTheme.bodyMedium,
                ),
                Slider(
                  min: 0.5,
                  max: 1.0,
                  divisions: 5,
                  value: widget.answerCardAlpha.clamp(0.5, 1.0),
                  onChanged: widget.onAnswerCardAlphaChanged,
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}
