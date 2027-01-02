import SwiftUI

/// What to do first, at the top of the portal's front page until it is done —
/// the web's `LaunchList`. The step to do next is open, with its words and its
/// button; the rest are a line each, still pressable, so nothing has to be
/// done in this order. A step waiting on NetLet says so rather than asking
/// twice. It can be put away on this phone, and the line it leaves brings it back.
struct LaunchCard: View {
    let list: LaunchList
    @AppStorage("netlet.portalLaunchHidden") private var hidden = false
    @Environment(AppModel.self) private var app
    @Environment(LanguageSettings.self) private var l

    private static let amber = Color(light: 0x8A5A00, dark: 0xE9D1A5)
    private static let amberPlate = Color(light: 0xFFF4DC, dark: 0x3D321A)

    private var progress: String {
        l.t("launch.progress", ["done": String(list.doneCount), "total": String(list.steps.count)])
    }

    var body: some View {
        if hidden { shut } else { open }
    }

    /// Put away: one line that brings it back.
    private var shut: some View {
        Button { hidden = false } label: {
            HStack(spacing: 8) {
                Image(systemName: "checklist").accessibilityHidden(true)
                Text(l.t("launch.show")).font(.inter(14, .semibold))
                Text(progress).font(.inter(14)).foregroundStyle(Brand.muted)
                Spacer(minLength: 0)
            }
            .foregroundStyle(Brand.navy)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.tap).pressFeels(.sidebarOpened)
        .accessibilityIdentifier("launch-show")
    }

    private var open: some View {
        VStack(alignment: .leading, spacing: 0) {
            heading
            ForEach(list.steps) { step in
                row(step)
                if step.id != list.steps.last?.id { Divider().overlay(Brand.line.opacity(0.6)) }
            }
            Divider().overlay(Brand.line.opacity(0.6))
            Button { hidden = true } label: {
                Text(l.t("launch.hide"))
                    .font(.inter(13, .semibold))
                    .foregroundStyle(Brand.muted)
                    .padding(.horizontal, 16)
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.tap).pressFeels(.sidebarClosed)
            .accessibilityIdentifier("launch-hide")
        }
        .portalSurface(cornerRadius: 16)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var heading: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(l.t(list.audience == "store" ? "launch.titleStore" : "launch.titleNetlet"))
                .font(.inter(18, .bold))
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier("launch-title")
            Text(progress).font(.inter(14)).opacity(0.85)
            GeometryReader { box in
                ZStack(alignment: .leading) {
                    Capsule().fill(.white.opacity(0.2))
                    Capsule().fill(Brand.orange)
                        .frame(width: box.size.width * CGFloat(list.doneCount) / CGFloat(max(list.steps.count, 1)))
                }
            }
            .frame(height: 8)
            .padding(.top, 8)
            .accessibilityHidden(true)
        }
        .foregroundStyle(.white)
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Brand.navyFill)
    }

    @ViewBuilder
    private func row(_ step: LaunchList.Step) -> some View {
        let name = l.t("launch.step.\(step.key)")
        if step.done {
            HStack(spacing: 12) {
                mark(step)
                Text(name).font(.inter(14)).foregroundStyle(Brand.muted)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text(verbatim: l.list([name, l.t("launch.doneMark")])))
        } else if step.waiting {
            words(step, name: name, note: l.t("launch.waiting.goLive"), said: l.t("launch.waitingMark"))
        } else if step == list.next || !step.opens {
            // The next one is open. So is one with no page of its own: its
            // words are all there is of it.
            openStep(step, name: name)
        } else {
            Button { go(step) } label: {
                HStack(spacing: 12) {
                    mark(step)
                    Text(name)
                        .font(.inter(15, .semibold))
                        .foregroundStyle(Brand.navy)
                        .multilineTextAlignment(.leading)
                    Spacer(minLength: 8)
                    Image(systemName: "chevron.right")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(Brand.chevron)
                        .flipsForRightToLeftLayoutDirection(true)
                        .accessibilityHidden(true)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .frame(minHeight: 48)
            }
            .buttonStyle(PressFillStyle(cornerRadius: 0))
            .accessibilityIdentifier("launch-step-\(step.key)")
        }
    }

    private func openStep(_ step: LaunchList.Step, name: String) -> some View {
        let isNext = step == list.next
        return VStack(alignment: .leading, spacing: 12) {
            words(step, name: name, note: l.t("launch.note.\(step.key)"), said: isNext ? l.t("launch.next") : nil)
            if step.opens {
                Button(l.t("launch.act.\(step.key)")) { go(step) }
                    .buttonStyle(PrimaryButtonStyle())
                    .accessibilityIdentifier("launch-act-\(step.key)")
                    .padding(.horizontal, 16)
                    .padding(.bottom, 16)
            }
        }
        .background(isNext ? Brand.accentWash : Color.clear)
    }

    /// A step's name over what it needs, read as one.
    private func words(_ step: LaunchList.Step, name: String, note: String, said: String?) -> some View {
        HStack(alignment: .top, spacing: 12) {
            mark(step)
            VStack(alignment: .leading, spacing: 3) {
                Text(name).font(.inter(15, .semibold)).foregroundStyle(Brand.navy)
                Text(note).font(.inter(14)).foregroundStyle(Brand.body)
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.top, 3)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.top, 12)
        .padding(.bottom, step.opens && !step.waiting ? 0 : 12)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: l.list([name, said].compactMap { $0 }) + ". " + note))
    }

    @ViewBuilder
    private func mark(_ step: LaunchList.Step) -> some View {
        ZStack {
            if step.done {
                Circle().fill(Brand.successFill)
                Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)).foregroundStyle(Brand.success)
            } else if step.waiting {
                Circle().fill(Self.amberPlate)
                Image(systemName: "hourglass").font(.system(size: 12, weight: .semibold)).foregroundStyle(Self.amber)
            } else {
                Circle().strokeBorder(step == list.next ? Brand.orange : Brand.line, lineWidth: 2)
            }
        }
        .frame(width: 26, height: 26)
        .accessibilityHidden(true)
    }

    private func go(_ step: LaunchList.Step) {
        guard let href = step.href else { return }
        app.open(.portal(href))
    }
}
