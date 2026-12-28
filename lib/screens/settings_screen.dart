import 'package:material_ui/material_ui.dart';
import '../core/theme/app_spacing.dart';

/// Material 3 Settings screen for Appearance, AI Answers, Recording, and Floating Icon options.
class SettingsScreen extends StatefulWidget {
  final String audioMode;
  final String videoQuality;
  final int iconSizeDp;
  final double iconAlpha;
  final ThemeMode themeMode;
  final String aiProvider;
  final String localModelName;
  final bool isPickingModel;
  final String geminiApiKey;
  final String answerMode;
  final ValueChanged<String> onAudioModeChanged;
  final ValueChanged<String> onVideoQualityChanged;
  final ValueChanged<int> onIconSizeChanged;
  final ValueChanged<double> onIconAlphaChanged;
  final ValueChanged<ThemeMode> onThemeModeChanged;
  final VoidCallback onPickLocalModel;
  final VoidCallback onDownloadLocalModel;
  final VoidCallback onGetAiStudioKey;
  final void Function(String provider, String apiKey, String answerMode)
  onAiSettingsChanged;

  const SettingsScreen({
    super.key,
    required this.audioMode,
    required this.videoQuality,
    required this.iconSizeDp,
    required this.iconAlpha,
    required this.themeMode,
    required this.aiProvider,
    required this.localModelName,
    required this.isPickingModel,
    required this.geminiApiKey,
    required this.answerMode,
    required this.onAudioModeChanged,
    required this.onVideoQualityChanged,
    required this.onIconSizeChanged,
    required this.onIconAlphaChanged,
    required this.onThemeModeChanged,
    required this.onPickLocalModel,
    required this.onDownloadLocalModel,
    required this.onGetAiStudioKey,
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
                SizedBox(
                  width: double.infinity,
                  child: SegmentedButton<String>(
                    showSelectedIcon: false,
                    segments: const [
                      ButtonSegment(
                        value: 'local',
                        icon: Icon(Icons.memory, size: 18),
                        label: Text('Offline Model'),
                      ),
                      ButtonSegment(
                        value: 'gemini',
                        icon: Icon(Icons.cloud_outlined, size: 18),
                        label: Text('Gemini API'),
                      ),
                    ],
                    selected: {widget.aiProvider},
                    onSelectionChanged: (s) => widget.onAiSettingsChanged(
                      s.first,
                      _apiKeyController.text.trim(),
                      widget.answerMode,
                    ),
                  ),
                ),
                const SizedBox(height: AppSpacing.md),
                if (widget.aiProvider == 'local') ...[
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    leading: Icon(
                      widget.localModelName.isNotEmpty
                          ? Icons.check_circle
                          : Icons.folder_open,
                      color: widget.localModelName.isNotEmpty
                          ? colorScheme.primary
                          : colorScheme.onSurfaceVariant,
                    ),
                    title: Text(
                      widget.localModelName.isNotEmpty
                          ? widget.localModelName
                          : 'No model file selected',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                    subtitle: Text(
                      widget.localModelName.isNotEmpty
                          ? 'Ready for offline screen answers'
                          : 'Select your downloaded Gemma .litertlm file',
                      style: textTheme.bodySmall?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                  ),
                  const SizedBox(height: AppSpacing.xs),
                  Wrap(
                    spacing: AppSpacing.sm,
                    runSpacing: AppSpacing.sm,
                    children: [
                      FilledButton.tonalIcon(
                        onPressed: widget.isPickingModel
                            ? null
                            : widget.onPickLocalModel,
                        icon: widget.isPickingModel
                            ? const SizedBox(
                                width: 18,
                                height: 18,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                ),
                              )
                            : const Icon(Icons.file_open),
                        label: Text(
                          widget.isPickingModel
                              ? 'Importing model...'
                              : 'Select Model File (.litertlm)',
                        ),
                      ),
                      OutlinedButton.icon(
                        onPressed: widget.onDownloadLocalModel,
                        icon: const Icon(Icons.download, size: 18),
                        label: const Text('Download Gemma 4 E2B'),
                      ),
                    ],
                  ),
                ] else ...[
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
                      widget.aiProvider,
                      val.trim(),
                      widget.answerMode,
                    ),
                  ),
                  const SizedBox(height: AppSpacing.sm),
                  Align(
                    alignment: Alignment.centerLeft,
                    child: OutlinedButton.icon(
                      onPressed: widget.onGetAiStudioKey,
                      icon: const Icon(Icons.open_in_new, size: 18),
                      label: const Text('Get Key from Google AI Studio'),
                    ),
                  ),
                ],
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
                        widget.aiProvider,
                        _apiKeyController.text.trim(),
                        s.first,
                      ),
                    ),
                  ],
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
                  'Recording',
                  style: textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                Text(
                  'Audio Source',
                  style: textTheme.bodyMedium?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
                const SizedBox(height: AppSpacing.sm),
                Wrap(
                  spacing: AppSpacing.sm,
                  runSpacing: AppSpacing.sm,
                  children: [
                    _audioChip(context, 'none', 'Mute', Icons.volume_off),
                    _audioChip(context, 'media', 'Media', Icons.music_note),
                    _audioChip(context, 'mic', 'Mic', Icons.mic),
                    _audioChip(
                      context,
                      'media_mic',
                      'Media + Mic',
                      Icons.record_voice_over,
                    ),
                  ],
                ),
                const Divider(),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text('Video Quality', style: textTheme.bodyLarge),
                    SegmentedButton<String>(
                      showSelectedIcon: false,
                      segments: const [
                        ButtonSegment(value: '720p', label: Text('720p')),
                        ButtonSegment(value: '1080p', label: Text('1080p')),
                      ],
                      selected: {widget.videoQuality},
                      onSelectionChanged: (s) =>
                          widget.onVideoQualityChanged(s.first),
                    ),
                  ],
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
                  'Floating Icon',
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
              ],
            ),
          ),
        ),
      ],
    );
  }

  Widget _audioChip(
    BuildContext context,
    String value,
    String label,
    IconData icon,
  ) {
    final colorScheme = Theme.of(context).colorScheme;
    final selected = widget.audioMode == value;

    return ChoiceChip(
      avatar: Icon(
        icon,
        size: 16,
        color: selected
            ? colorScheme.onSecondaryContainer
            : colorScheme.onSurfaceVariant,
      ),
      label: Text(label),
      selected: selected,
      showCheckmark: false,
      onSelected: (_) => widget.onAudioModeChanged(value),
    );
  }
}
