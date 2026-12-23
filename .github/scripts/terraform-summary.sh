#!/usr/bin/env bash
# Describe a Terraform plan without showing its contents: this repository is public.
#
# Reads `terraform show -json <plan>` on stdin.
#   summary   Markdown with action counts and resource types only
#   digest    hash of the exact changes, with sensitive values masked first
set -euo pipefail

CHANGES='
  def action:
    if . == ["create"] then "add"
    elif . == ["update"] then "change"
    elif . == ["delete"] then "destroy"
    elif (index("create") != null and index("delete") != null) then "replace"
    else join("+") end;
  [.resource_changes[]? | select(.change.actions != ["no-op"] and .change.actions != ["read"])]
'

case "${1:-}" in
  summary)
    jq -r "$CHANGES"' as $changes
      | ([.output_changes // {} | .[] | select(.actions != ["no-op"])] | length) as $outputs
      | ($changes | map(.change.actions | action)) as $actions
      | def total($name): $actions | map(select(. == $name)) | length;
        if ($changes | length) == 0 and $outputs == 0 then "No changes. AWS matches the code."
        else
          "**\(total("add")) to add, \(total("change")) to change, \(total("replace")) to replace, \(total("destroy")) to destroy.**",
          (if total("replace") + total("destroy") > 0
            then "", "> [!WARNING]", "> This removes or rebuilds something. Check the full plan on your own machine before you approve it."
            else empty end),
          (if ($changes | length) > 0 then
            "", "| Action | Resource type | Count |", "|---|---|---|",
            ($changes | group_by([(.change.actions | action), .type])[]
              | "| \(.[0].change.actions | action) | `\(.[0].type)` | \(length) |")
            else empty end),
          (if $outputs > 0 then "", "Terraform outputs that change: \($outputs)" else empty end)
        end'
    ;;
  digest)
    jq -cS '
      def mask($s):
        if $s == true then "(sensitive)"
        elif type == "object" then
          with_entries(.key as $k | .value |= mask(if ($s | type) == "object" then $s[$k] else null end))
        elif type == "array" then
          [range(length) as $i | .[$i] | mask(if ($s | type) == "array" then $s[$i] else null end)]
        else . end;
      def shown: {actions, before: (.before_sensitive as $s | .before | mask($s)),
                  after: (.after_sensitive as $s | .after | mask($s)), after_unknown};
      {resources: ('"$CHANGES"' | map({address, change: (.change | shown)}) | sort_by(.address)),
       outputs: (.output_changes // {} | map_values(select(.actions != ["no-op"]) | shown))}' |
      sha256sum | cut -d' ' -f1
    ;;
  *)
    echo "usage: terraform-summary.sh summary|digest < plan.json" >&2
    exit 2
    ;;
esac
