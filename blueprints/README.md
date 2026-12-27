# Add tasks with Home Assistant Assist

The English command **“Add … to Donetick”** creates a one-time task immediately. Anyone who can issue it uses the selected Home Assistant integration's permissions. Kiosk profiles, Quick Add settings and the plugin token do not control this automation.

## Setup

1. Configure the [Donetick integration](https://github.com/donetick/donetick-hass-integration) in Home Assistant. In **Developer tools → Actions**, check that [`donetick.create_task`](https://github.com/donetick/donetick-hass-integration/blob/main/custom_components/donetick/services.yaml) offers **Assignee username** and **Reward points**. The account needs task creation permission, plus edit permission for assignment and points.
2. In **Settings → Automations & scenes → Blueprints → Import blueprint**, paste the GitHub URL of [donetick_assist.yaml](donetick_assist.yaml), then [preview and import](https://www.home-assistant.io/docs/automation/using_blueprints/). For local testing, copy the YAML to `config/blueprints/automation/donetick/donetick_assist.yaml` and reload automations.
3. Create **one** automation from the blueprint. Choose the Donetick account. In **Spoken names**, map each name to an exact active username, for example `{"Adam":"adam123","Mary Jane":"mj"}`. Leave `{}` for just the creator and Anyone. Optionally enable **Allow points by voice** and save.
4. Use Assist with the Home Assistant conversation agent in English. Try typing a command first. A successful test creates a real task.

## Examples

| Say or type | Expected result |
| --- | --- |
| Add water the plants to Donetick | Assigned to the creator, no due date |
| Add tidy the kitchen for Anyone today to Donetick | Unassigned, due today |
| Add feed the cat for Mary Jane due tomorrow to Donetick | Assigned to `mj`, due tomorrow |
| Add wash the dishes for Adam worth 10 points to Donetick | Assigned to `adam123`, worth 10 points if enabled |
| Add groceries for Adam due tomorrow worth five points to Donetick | Assigned to `adam123`, due tomorrow, worth 5 points if enabled |

Use the order **task → for name → day → worth N points**. Only the task is required. Dates mean the end of today or tomorrow in Home Assistant's time zone. Use digits from 0 to 100 or words from zero to ten. The words `for`, `due`, `today`, `tomorrow`, `worth`, `point` and `points` are reserved. Use the board for titles containing them.

Unmapped or ambiguous names and disallowed points stop the command. The integration checks mapped usernames against [active members](https://github.com/donetick/donetick-hass-integration/blob/main/custom_components/donetick/action_selectors.py). If Assist reports an error or stays silent, **check Donetick before repeating**. The [action](https://github.com/donetick/donetick-hass-integration/blob/main/custom_components/donetick/__init__.py) can create a task before saving its assignment and points. Edit any existing task. The automation runs one request at a time and never retries. A later repeat is a new request.

Run `uv run blueprints/test_assist.py` from the repository root to test the blueprint with Home Assistant Core, HassIL and a simulated Donetick action.
