import 'package:material_ui/material_ui.dart';
import '../core/theme/app_spacing.dart';

/// Material 3 Settings screen for Appearance, Recording, and Floating Icon options.
class SettingsScreen extends StatelessWidget {
  final String audioMode;
  final String videoQuality;
  final int iconSizeDp;
  final double iconAlpha;
  final ThemeMode themeMode;
  final ValueChanged<String> onAudioModeChanged;
  final ValueChanged<String> onVideoQualityChanged;
  final ValueChanged<int> onIconSizeChanged;
  final ValueChanged<double> onIconAlphaChanged;
  final ValueChanged<ThemeMode> onThemeModeChanged;

  const SettingsScreen({
    super.key,
    required this.audioMode,
    required this.videoQuality,
    required this.iconSizeDp,
    required this.iconAlpha,
    required this.themeMode,
    required this.onAudioModeChanged,
    required this.onVideoQualityChanged,
    required this.onIconSizeChanged,
    required this.onIconAlphaChanged,
    required this.onThemeModeChanged,
  });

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
                    selected: {themeMode},
                    onSelectionChanged: (s) => onThemeModeChanged(s.first),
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
                      selected: {videoQuality},
                      onSelectionChanged: (s) => onVideoQualityChanged(s.first),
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
                Text('Icon Size: $iconSizeDp dp', style: textTheme.bodyMedium),
                Slider(
                  min: 44,
                  max: 72,
                  divisions: 7,
                  value: iconSizeDp.toDouble(),
                  onChanged: (v) => onIconSizeChanged(v.round()),
                ),
                Text(
                  'Icon Opacity: ${(iconAlpha * 100).round()}%',
                  style: textTheme.bodyMedium,
                ),
                Slider(
                  min: 0.4,
                  max: 1.0,
                  divisions: 6,
                  value: iconAlpha,
                  onChanged: onIconAlphaChanged,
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
    final selected = audioMode == value;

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
      onSelected: (_) => onAudioModeChanged(value),
    );
  }
}
