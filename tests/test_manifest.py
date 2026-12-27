"""Check plugin metadata against Kiosk Satellite's requirements."""
import json
import math
from pathlib import Path
import struct
import unittest

ROOT = Path(__file__).resolve().parents[1]


class ManifestTest(unittest.TestCase):
    def test_screensaver_is_opt_in_and_does_not_control_kiosk_mode(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        setting = next(s for s in manifest['settings'] if s['key'] == 'screensaver')
        self.assertEqual(setting['type'], 'boolean')
        self.assertIs(setting['default'], False)
        self.assertIn('screensaver', manifest['capabilities'])
        self.assertNotIn('screensaver.mode', manifest['capabilities'])
        self.assertEqual(manifest['apiVersion'], 1)

    def test_quick_add_is_opt_in_and_never_a_command(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        settings = {s['key']: s for s in manifest['settings']}
        for key in ('quickAdd', 'quickAddPoints'):
            self.assertEqual(settings[key]['type'], 'boolean')
            self.assertIs(settings[key]['default'], False)
            self.assertNotIn(key, {c['id'] for c in manifest['commands']})
        self.assertEqual(settings['quickAddPoints']['visibleWhen'], {'key': 'quickAdd', 'equals': True})

    def test_dashboard_card_only_opens_the_board(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        self.assertTrue({'dashboard.card', 'host.read'} <= set(manifest['capabilities']))
        self.assertGreaterEqual(tuple(map(int, manifest['minAppVersion'].split('.'))), (2026, 12, 29))
        card = next(c for c in manifest['dashboard']['cards'] if c['key'] == 'chores')
        self.assertEqual(card['size'], {'columns': 12, 'rows': 'auto'})
        self.assertTrue(any(s['key'] == 'show_titles' and s['type'] == 'switch' for s in card['settings']))
        template = (ROOT / 'assets' / card['template']).read_bytes()
        self.assertLessEqual(len(template), 64 * 1024)
        root = json.loads(template)
        self.assertEqual(root['tap'], {'action': 'navigate', 'navigation_path': 'ks://view/donetick/tasks'})
        self.assertEqual(template.count(b'"action"'), 1)
        self.assertIn('now.ms < data.chores.expires', root['let']['fresh'])
        self.assertEqual(root['let']['rows'], '=fresh ? data.chores.items : []')
        for binding in (b'config.show_titles', b'item.title', b'time(item.due)', b'data.chores.count'):
            self.assertIn(binding, template)

    def test_tasks_view_uses_native_tabs_and_refresh(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        self.assertIn('view', manifest['capabilities'])
        view = next(v for v in manifest['views'] if v['key'] == 'tasks')
        self.assertIs(view['quickControls'], True)
        self.assertEqual(view['layout'], 'standard')
        self.assertEqual([(tab['id'], tab['label']) for tab in view['tabs']],
                         [('today', 'Today'), ('agenda', 'Agenda'), ('family', 'Family'), ('week', 'Week')])
        self.assertEqual(view['actions'], [
            {'id': 'refresh', 'label': 'Refresh', 'icon': 'mdi:refresh', 'primary': False}
        ])

    def test_space_is_independent_and_redemption_is_opt_in(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        view = next(v for v in manifest['views'] if v['key'] == 'space')
        self.assertEqual(view['title'], 'My Space')
        self.assertTrue(view['quickControls'])
        self.assertEqual([a['id'] for a in view['actions']], ['refresh'])
        setting = next(s for s in manifest['settings'] if s['key'] == 'allowRedemption')
        self.assertEqual(setting['type'], 'boolean')
        self.assertIs(setting['default'], False)
        self.assertFalse(any('redeem' in c['id'].lower() for c in manifest['commands']))

    def test_listing_icon_is_a_256_pixel_png(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        self.assertEqual(manifest['icon'], 'icon.png')
        icon = (ROOT / 'assets' / manifest['icon']).read_bytes()
        self.assertLessEqual(len(icon), 256 * 1024)
        self.assertEqual(icon[:16], b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR')
        self.assertEqual(struct.unpack('>II', icon[16:24]), (256, 256))

    def test_numeric_settings_have_host_required_bounds(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        for setting in manifest['settings']:
            if setting['type'] != 'number':
                continue
            with self.subTest(key=setting['key']):
                for key in ['min', 'max', 'default']:
                    self.assertIn(key, setting, f'Missing required numeric {key}')
                    self.assertIsInstance(setting[key], (int, float))
                    self.assertTrue(math.isfinite(setting[key]))
                low, high = setting['min'], setting['max']
                step = setting.get('step', 1)
                self.assertTrue(math.isfinite(step) and step > 0)
                self.assertLess(low, high)
                self.assertTrue(low <= setting['default'] <= high)
                stops = (high - low) / step
                if setting.get('input', 'slider') == 'slider':
                    self.assertTrue(1 <= stops <= 10000)
                    self.assertAlmostEqual(stops, round(stops), places=5)
                default_stop = (setting['default'] - low) / step
                self.assertAlmostEqual(default_stop, round(default_stop), places=5)

    def test_face_focus_is_optional_and_declares_permissions(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        settings = {s['key']: s for s in manifest['settings']}
        self.assertIs(settings['faceFocus']['default'], False)
        self.assertTrue({'host.read', 'vision.match'} <= set(manifest['capabilities']))
        self.assertNotIn('face.recognition', manifest['capabilities'])
        self.assertGreaterEqual(tuple(map(int, manifest['minAppVersion'].split('.'))), (2026, 12, 20))
        self.assertEqual(settings['faceResetSeconds']['visibleWhen'], {'key': 'faceFocus', 'equals': True})
        reset = settings['faceResetSeconds']
        self.assertEqual((reset['min'], reset['max'], reset['default']), (5, 300, 30))

    def test_profiles_are_optional_and_share_person_choices_without_recognition(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        settings = {s['key']: s for s in manifest['settings']}
        self.assertEqual(settings['profileFocus']['type'], 'boolean')
        self.assertIs(settings['profileFocus']['default'], False)
        self.assertEqual(settings['faceFocus']['visibleWhen'], {'key': 'profileFocus', 'equals': False})
        self.assertNotIn('visibleWhen', settings['faceMappings'])
        self.assertEqual(settings['faceMappings']['default'], [])
        self.assertEqual(settings['faceMappings']['row']['title'], 'person')
        self.assertEqual({f['key'] for f in settings['faceMappings']['fields']}, {'person', 'owner'})
        person = next(f for f in settings['faceMappings']['fields'] if f['key'] == 'person')
        self.assertEqual((person['type'], person['domain']), ('entity', 'person'))
        owner = next(f for f in settings['faceMappings']['fields'] if f['key'] == 'owner')
        self.assertEqual(owner['type'], 'string')
        self.assertEqual(owner['choices'], 'plugin')
        self.assertIn('refresh', owner['emptyText'])

    def test_refresh_range_matches_runtime_limits(self):
        manifest = json.loads((ROOT / 'kiosk-satellite-plugin.json').read_text())
        refresh = next(s for s in manifest['settings'] if s['key'] == 'refreshSeconds')
        self.assertEqual((refresh['min'], refresh['max'], refresh['step']), (30, 3600, 1))


if __name__ == '__main__':
    unittest.main()
