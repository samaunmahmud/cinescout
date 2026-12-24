import axe from 'axe-core'

/**
 * The WCAG 2.1 A and AA rules, which is the bar the project holds itself to.
 *
 * axe only finds the machine-checkable part of WCAG — roughly a third of it — so a clean run means no
 * known automated failure, not that a page is usable with a screen reader. The rest is still a human job.
 */
const WCAG_21_AA = { runOnly: { type: 'tag' as const, values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] } }

export interface Finding {
  id: string
  impact: string
  help: string
  /** A CSS path to each element that failed, so a failure says where to look. */
  where: string[]
}

/** Every WCAG 2.1 AA failure axe can see in `container`, as something a test failure can print. */
export async function axeFindings(container: HTMLElement): Promise<Finding[]> {
  const { violations } = await axe.run(container, WCAG_21_AA)
  return violations.map((v) => ({
    id: v.id,
    impact: v.impact ?? 'unknown',
    help: v.help,
    where: v.nodes.map((n) => n.target.join(' ')),
  }))
}
