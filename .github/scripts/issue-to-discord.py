"""Posts GitHub issues and their replies to a Discord forum channel (run by issue-to-discord.yml).

Each issue becomes one forum post; its replies go into that post. Which post belongs to which issue is kept in
threads.json on the repository's discord-threads branch.

Environment: WEBHOOK (the forum channel's webhook URL), TOKEN (a GitHub token that can read issues and write
contents), optional TAG_ID (a forum tag to put on new posts), and the GITHUB_* values Actions provides.
"""
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.request

API = os.environ.get("GITHUB_API_URL", "https://api.github.com")
REPO = os.environ["GITHUB_REPOSITORY"]
BRANCH = "discord-threads"
FILE = "threads.json"
AGENT = "issue-to-discord"


def github(method, path, body=None):
    request = urllib.request.Request(
        API + path, method=method,
        data=None if body is None else json.dumps(body).encode("utf-8"),
        headers={"Authorization": "Bearer " + os.environ["TOKEN"], "Accept": "application/vnd.github+json",
                 "Content-Type": "application/json", "User-Agent": AGENT})
    with urllib.request.urlopen(request) as response:
        return json.load(response)


def load_threads():
    """Returns ({issue number: Discord thread id}, file sha); empty when the file doesn't exist yet."""
    try:
        found = github("GET", "/repos/{}/contents/{}?ref={}".format(REPO, FILE, BRANCH))
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return {}, None
        raise
    return json.loads(base64.b64decode(found["content"])), found["sha"]


def save_thread(number, thread):
    for _ in range(5):
        threads, sha = load_threads()
        threads[str(number)] = thread
        text = json.dumps(threads, indent=1, sort_keys=True) + "\n"
        body = {"message": "Issue {} is Discord post {}".format(number, thread), "branch": BRANCH,  # no "#": that would link the issue
                "content": base64.b64encode(text.encode("utf-8")).decode("ascii")}
        if sha:
            body["sha"] = sha
        try:
            github("PUT", "/repos/{}/contents/{}".format(REPO, FILE), body)
            return
        except urllib.error.HTTPError as error:
            if error.code in (409, 422):  # someone else saved first: read again and retry
                time.sleep(2)
                continue
            raise
    sys.exit("Could not save the Discord post for issue #{} in {} on the {} branch.".format(number, FILE, BRANCH))


def cut(text, limit):
    return text if len(text) <= limit else text[:limit - 1] + "…"


def discord(payload, thread=None):
    """Sends one webhook message (a new forum post when thread is None) and returns Discord's reply."""
    url = os.environ["WEBHOOK"]
    url += ("&" if "?" in url else "?") + "wait=true" + ("&thread_id=" + thread if thread else "")
    payload = dict(payload, allowed_mentions={"parse": []})
    for _ in range(5):
        request = urllib.request.Request(url, method="POST", data=json.dumps(payload).encode("utf-8"),
                                         headers={"Content-Type": "application/json", "User-Agent": AGENT})
        try:
            with urllib.request.urlopen(request) as response:
                time.sleep(1)  # stay well under Discord's webhook rate limit
                return json.load(response)
        except urllib.error.HTTPError as error:
            text = error.read().decode("utf-8", "replace")
            if error.code == 429:
                time.sleep(float(json.loads(text).get("retry_after", 2)) + 0.5)
                continue
            sys.exit("Discord refused the post: {} {}".format(error.code, text))
    sys.exit("Discord kept asking to slow down.")


def as_author(user):
    return {"username": cut("{} (GitHub)".format(user["login"]), 80), "avatar_url": user["avatar_url"]}


def new_post(issue):
    head = "**Issue #{}:** <{}>\n\n".format(issue["number"], issue["html_url"])
    body = (issue.get("body") or "").strip() or "(no description)"
    payload = dict(as_author(issue["user"]),
                   thread_name=cut("#{} {}".format(issue["number"], issue["title"]), 100),
                   content=head + cut(body, 2000 - len(head)))
    if os.environ.get("TAG_ID"):
        payload["applied_tags"] = [os.environ["TAG_ID"]]
    thread = discord(payload)["channel_id"]
    save_thread(issue["number"], thread)
    print("Issue #{} posted as Discord post {}.".format(issue["number"], thread))
    return thread


def reply(comment, thread):
    foot = "\n-# [Reply on GitHub](<{}>)".format(comment["html_url"])
    body = (comment.get("body") or "").strip() or "(empty reply)"
    discord(dict(as_author(comment["user"]), content=cut(body, 2000 - len(foot)) + foot), thread)


def comments_of(number):
    page, found = 1, []
    while True:
        batch = github("GET", "/repos/{}/issues/{}/comments?per_page=100&page={}".format(REPO, number, page))
        found += batch
        if len(batch) < 100:
            return found
        page += 1


def main():
    if not os.environ.get("WEBHOOK"):
        print("DISCORD_WEBHOOK_URL is not set; nothing posted.")
        return
    event = json.load(open(os.environ["GITHUB_EVENT_PATH"], encoding="utf-8"))
    kind = os.environ["GITHUB_EVENT_NAME"]

    if kind == "issues":
        new_post(event["issue"])

    elif kind == "issue_comment":
        issue, comment = event["issue"], event["comment"]
        if "pull_request" in issue:
            return
        thread = None
        for _ in range(6):  # the issue's own post may still be on its way
            thread = load_threads()[0].get(str(issue["number"]))
            if thread:
                break
            time.sleep(10)
        if not thread:
            print("Issue #{} has no Discord post yet; reply not posted.".format(issue["number"]))
            return
        reply(comment, thread)
        print("Reply on issue #{} posted to Discord post {}.".format(issue["number"], thread))

    elif kind == "workflow_dispatch":
        inputs = event.get("inputs") or {}
        number = str(inputs["issue"]).strip()
        thread = str(inputs.get("thread") or "").strip()
        issue = github("GET", "/repos/{}/issues/{}".format(REPO, number))
        if "pull_request" in issue:
            print("#{} is a pull request, not an issue; nothing posted.".format(number))
            return
        if thread:
            save_thread(issue["number"], thread)
            print("Issue #{} linked to existing Discord post {}.".format(number, thread))
        else:
            known = load_threads()[0].get(number)
            if known:
                print("Issue #{} is already Discord post {}; nothing posted.".format(number, known))
                return
            thread = new_post(issue)
        replies = comments_of(number)
        for comment in replies:
            reply(comment, thread)
        print("{} repl{} posted.".format(len(replies), "y" if len(replies) == 1 else "ies"))


if __name__ == "__main__":
    main()
