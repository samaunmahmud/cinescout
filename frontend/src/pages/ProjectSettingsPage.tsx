import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ChevronLeft, CloudRain, Copy, Crown, Link2, Mail, Plane, Radar, UserPlus, Users } from 'lucide-react'
import { useId, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { fieldErrors, isNotFound } from '../api/errors'
import { queryKeys } from '../api/queryKeys'
import type { AddMemberResult, Crew, Invite, Member, Project, ProjectRole, ProjectSettings, ScoutFilters } from '../api/types'
import { useSession } from '../auth/context'
import { ConfirmDelete } from '../components/ConfirmDelete'
import { ScoutFiltersForm } from '../components/ScoutFiltersForm'
import { Stamp } from '../components/stickers'
import { Card, Eyebrow, Section, Tabs, type TabItem } from '../components/surfaces'
import { Button, ErrorAlert, Spinner, TextField } from '../components/ui'
import { formatDate } from '../lib/format'
import { describeFilters } from '../lib/scoutFilters'
import { usePageTitle } from '../lib/usePageTitle'
import { NotFoundPage } from './NotFoundPage'

const roleLabels: Record<ProjectRole, string> = { OWNER: 'Owner', EDITOR: 'Editor', VIEWER: 'Viewer' }
const roleHints: Record<ProjectRole, string> = {
  OWNER: 'Runs the project and its crew',
  EDITOR: 'Scouts, edits and writes to venues',
  VIEWER: 'Reads everything, changes nothing',
}

/** A project's settings, starting with its crew. */
export function ProjectSettingsPage() {
  const { projectId = '' } = useParams()
  const { api } = useSession()
  const project = useQuery({ queryKey: queryKeys.project(projectId), queryFn: () => api.projects.get(projectId) })
  usePageTitle(project.data ? `Settings · ${project.data.title}` : 'Project settings')

  if (project.isPending) return <Spinner label="Loading project" />
  if (project.isError) {
    if (isNotFound(project.error)) return <NotFoundPage />
    return <ErrorAlert error={project.error} onRetry={() => project.refetch()} />
  }
  return <Settings project={project.data} />
}

type TabKey = 'members' | 'scouting' | 'outreach' | 'weather' | 'aerial'

const tabs: TabItem<TabKey>[] = [
  { key: 'members', label: 'Members', icon: Users },
  { key: 'scouting', label: 'Scouting', icon: Radar },
  { key: 'outreach', label: 'Outreach', icon: Mail },
  { key: 'weather', label: 'Weather', icon: CloudRain },
  { key: 'aerial', label: 'Aerial', icon: Plane },
]

function Settings({ project }: { project: Project }) {
  const [params, setParams] = useSearchParams()
  const tab = tabs.find((item) => item.key === params.get('tab'))?.key ?? 'members'
  return (
    <div className="space-y-8">
      <Link
        to={`/projects/${project.id}`}
        className="inline-flex items-center gap-1 text-sm font-medium text-muted hover:text-ink"
      >
        <ChevronLeft aria-hidden className="size-4" />
        {project.title}
      </Link>
      <header className="space-y-2">
        <Eyebrow icon={Users}>{project.title}</Eyebrow>
        <h1 className="font-display text-5xl leading-none">Project settings</h1>
        <p className="text-muted">
          You are this project’s <strong className="text-ink">{roleLabels[project.role].toLowerCase()}</strong>: {roleHints[project.role].toLowerCase()}.
        </p>
      </header>
      <Tabs label="Project settings" items={tabs} selected={tab} onSelect={(key) => setParams(key === 'members' ? {} : { tab: key })}>
        {tab === 'members' && <MembersPanel project={project} />}
        {tab === 'scouting' && <ScoutingPanel project={project} />}
        {tab === 'outreach' && <OutreachPanel project={project} />}
        {tab === 'weather' && <WeatherPanel project={project} />}
        {tab === 'aerial' && <AerialPanel project={project} />}
      </Tabs>
    </div>
  )
}

/** The project's default scouting filters: every run keeps to them unless it brings its own. */
function ScoutingPanel({ project }: { project: Project }) {
  const { api } = useSession()
  const queryClient = useQueryClient()
  const editable = project.role !== 'VIEWER'
  const [saved, setSaved] = useState(false)
  const filters = useQuery({ queryKey: queryKeys.scoutFilters(project.id), queryFn: () => api.projects.scoutFilters(project.id) })
  const save = useMutation({
    mutationFn: (next: ScoutFilters) => api.projects.setScoutFilters(project.id, next),
    onSuccess: (stored) => {
      queryClient.setQueryData(queryKeys.scoutFilters(project.id), stored)
      setSaved(true)
    },
  })
  return (
    <Section
      titleId="scouting-heading"
      title="Scouting filters"
      eyebrow="Every run keeps to these"
      icon={Radar}
      description={project.locationArea ? `On top of the location area, ${project.locationArea}.` : 'On top of the project’s location area.'}
    >
      {filters.isPending ? (
        <Spinner label="Loading the filters" />
      ) : filters.isError ? (
        <ErrorAlert error={filters.error} onRetry={() => filters.refetch()} />
      ) : editable ? (
        <Card className="space-y-3 p-5">
          {saved && !save.isPending && (
            <p role="status" className="rounded-lg border-2 border-go-mid bg-go-wash px-3 py-2 text-sm text-go-ink">
              Saved. {describeFilters(filters.data)}
            </p>
          )}
          <ScoutFiltersForm
            key={JSON.stringify(filters.data)}
            initial={filters.data}
            submitLabel="Save filters"
            busy={save.isPending}
            error={save.error}
            onSubmit={(next) => {
              setSaved(false)
              save.mutate(next)
            }}
          />
        </Card>
      ) : (
        <p className="text-[15px] text-graphite">{describeFilters(filters.data)}</p>
      )}
    </Section>
  )
}

/** How long a sent email may go unanswered before CineScout flags it for a follow-up. */
function OutreachPanel({ project }: { project: Project }) {
  const { api } = useSession()
  const queryClient = useQueryClient()
  const editable = project.role !== 'VIEWER'
  const settings = useQuery({ queryKey: queryKeys.projectSettings(project.id), queryFn: () => api.projects.settings(project.id) })
  const save = useMutation({
    mutationFn: (next: ProjectSettings) => api.projects.setSettings(project.id, next),
    onSuccess: (stored) => queryClient.setQueryData(queryKeys.projectSettings(project.id), stored),
  })
  return (
    <Section
      titleId="follow-up-heading"
      title="Follow-ups"
      eyebrow="Chasing unanswered emails"
      icon={Mail}
      description="Once a day CineScout looks for emails marked as sent that have had no answer, and flags them “Follow up”."
    >
      {settings.isPending ? (
        <Spinner label="Loading the settings" />
      ) : settings.isError ? (
        <ErrorAlert error={settings.error} onRetry={() => settings.refetch()} />
      ) : editable ? (
        <Card className="p-5">
          <FollowUpForm
            key={settings.data.followUpDays}
            initial={settings.data.followUpDays}
            busy={save.isPending}
            saved={save.isSuccess}
            error={save.error}
            onSubmit={(followUpDays) => save.mutate({ ...settings.data, followUpDays })}
          />
        </Card>
      ) : (
        <p className="text-[15px] text-graphite">{followUpSentence(settings.data.followUpDays)}</p>
      )}
    </Section>
  )
}

/** The weather watch's thresholds: from what chance of rain and what wind a shoot day raises an alert. */
function WeatherPanel({ project }: { project: Project }) {
  const { api } = useSession()
  const queryClient = useQueryClient()
  const editable = project.role !== 'VIEWER'
  const settings = useQuery({ queryKey: queryKeys.projectSettings(project.id), queryFn: () => api.projects.settings(project.id) })
  const save = useMutation({
    mutationFn: (next: ProjectSettings) => api.projects.setSettings(project.id, next),
    onSuccess: (stored) => queryClient.setQueryData(queryKeys.projectSettings(project.id), stored),
  })
  return (
    <Section
      titleId="weather-heading"
      title="Weather watch"
      eyebrow="Alerts before a shoot day"
      icon={CloudRain}
      description="Every morning CineScout checks the forecast at each confirmed venue shooting in the next seven days, and alerts the crew when rain or wind crosses these thresholds, naming the scene’s cover sets."
    >
      {settings.isPending ? (
        <Spinner label="Loading the settings" />
      ) : settings.isError ? (
        <ErrorAlert error={settings.error} onRetry={() => settings.refetch()} />
      ) : editable ? (
        <Card className="p-5">
          <WeatherForm
            key={`${settings.data.rainAlertPercent}-${settings.data.windAlertKmh}`}
            initial={settings.data}
            busy={save.isPending}
            saved={save.isSuccess}
            error={save.error}
            onSubmit={(rainAlertPercent, windAlertKmh) => save.mutate({ ...settings.data, rainAlertPercent, windAlertKmh })}
          />
        </Card>
      ) : (
        <p className="text-[15px] text-graphite">{weatherSentence(settings.data)}</p>
      )}
    </Section>
  )
}

/** The aerial unit: what it flies and how high, so a venue's logistics can say whether the wind allows the shot. */
function AerialPanel({ project }: { project: Project }) {
  const { api } = useSession()
  const queryClient = useQueryClient()
  const editable = project.role !== 'VIEWER'
  const settings = useQuery({ queryKey: queryKeys.projectSettings(project.id), queryFn: () => api.projects.settings(project.id) })
  const save = useMutation({
    mutationFn: (next: ProjectSettings) => api.projects.setSettings(project.id, next),
    onSuccess: (stored) => queryClient.setQueryData(queryKeys.projectSettings(project.id), stored),
  })
  return (
    <Section
      titleId="aerial-heading"
      title="Aerial unit"
      eyebrow="Whether the wind allows the shot"
      icon={Plane}
      description="A weather forecast gives the wind at 10 m. An aircraft holding a shot a hundred metres up is in a stronger one. Describe the unit and each venue’s logistics will read the wind at that height, hour by hour, against what the aircraft takes."
    >
      {settings.isPending ? (
        <Spinner label="Loading the settings" />
      ) : settings.isError ? (
        <ErrorAlert error={settings.error} onRetry={() => settings.refetch()} />
      ) : editable ? (
        <Card className="p-5">
          <AerialForm
            key={`${settings.data.aerialInFlightKmh}-${settings.data.aerialTakeoffKmh}-${settings.data.aerialHeightM}`}
            initial={settings.data}
            busy={save.isPending}
            saved={save.isSuccess}
            error={save.error}
            onSubmit={(next) => save.mutate({ ...settings.data, ...next })}
          />
        </Card>
      ) : (
        <p className="text-[15px] text-graphite">{aerialSentence(settings.data)}</p>
      )}
    </Section>
  )
}

function aerialSentence(settings: ProjectSettings): string {
  if (settings.aerialInFlightKmh == null || settings.aerialTakeoffKmh == null || settings.aerialHeightM == null) {
    return 'This production flies no aerial unit, so its venues get no aerial section.'
  }
  const what = settings.aerialAircraft ? `${settings.aerialAircraft}, flown` : 'Aerial shots are flown'
  return `${what} at ${settings.aerialHeightM} m, with published limits of ${settings.aerialInFlightKmh} km/h in flight and ${settings.aerialTakeoffKmh} km/h to take off and land.`
}

type AerialFields = Pick<ProjectSettings, 'aerialAircraft' | 'aerialInFlightKmh' | 'aerialTakeoffKmh' | 'aerialHeightM'>

function AerialForm({
  initial,
  busy,
  saved,
  error,
  onSubmit,
}: {
  initial: ProjectSettings
  busy: boolean
  saved: boolean
  error: unknown
  onSubmit: (fields: AerialFields) => void
}) {
  const flies = initial.aerialInFlightKmh != null && initial.aerialTakeoffKmh != null && initial.aerialHeightM != null
  const [hasUnit, setHasUnit] = useState(flies)
  const [aircraft, setAircraft] = useState(initial.aerialAircraft ?? '')
  const [inFlight, setInFlight] = useState(initial.aerialInFlightKmh == null ? '' : String(initial.aerialInFlightKmh))
  const [takeoff, setTakeoff] = useState(initial.aerialTakeoffKmh == null ? '' : String(initial.aerialTakeoffKmh))
  const [height, setHeight] = useState(initial.aerialHeightM == null ? '' : String(initial.aerialHeightM))
  const checkboxId = useId()

  const inFlightValue = Number(inFlight)
  const takeoffValue = Number(takeoff)
  const heightValue = Number(height)
  const inFlightValid = Number.isInteger(inFlightValue) && inFlightValue >= 5 && inFlightValue <= 200
  const takeoffValid = Number.isInteger(takeoffValue) && takeoffValue >= 5 && takeoffValue <= 200
  const heightValid = Number.isInteger(heightValue) && heightValue >= 1 && heightValue <= 180
  // The aircraft cannot be published to take less in flight than it takes off in.
  const orderValid = !inFlightValid || !takeoffValid || takeoffValue <= inFlightValue
  const valid = !hasUnit || (inFlightValid && takeoffValid && heightValid && orderValid)
  const server = fieldErrors(error)

  function submit(e: FormEvent) {
    e.preventDefault()
    if (!valid) return
    onSubmit(
      hasUnit
        ? {
            aerialAircraft: aircraft.trim() === '' ? null : aircraft.trim(),
            aerialInFlightKmh: inFlightValue,
            aerialTakeoffKmh: takeoffValue,
            aerialHeightM: heightValue,
          }
        : { aerialAircraft: null, aerialInFlightKmh: null, aerialTakeoffKmh: null, aerialHeightM: null },
    )
  }

  return (
    <form onSubmit={submit} aria-label="Aerial unit settings" className="space-y-3" noValidate>
      {saved && !busy && (
        <p role="status" className="rounded-lg border-2 border-go-mid bg-go-wash px-3 py-2 text-sm text-go-ink">
          Saved. {aerialSentence(initial)}
        </p>
      )}
      <ErrorAlert error={error} />
      <div className="flex items-start gap-2">
        <input
          id={checkboxId}
          type="checkbox"
          className="mt-1 size-4 accent-cue-ink"
          checked={hasUnit}
          onChange={(e) => setHasUnit(e.target.checked)}
        />
        <label htmlFor={checkboxId} className="text-[15px]">
          This production flies an aerial unit
        </label>
      </div>
      {hasUnit && (
        <>
          <TextField
            label="Aircraft (optional)"
            className="max-w-80"
            value={aircraft}
            maxLength={120}
            onChange={(e) => setAircraft(e.target.value)}
            hint="Named in the report, so the crew knows whose limits these are."
            error={server.aerialAircraft}
          />
          <div className="flex flex-wrap gap-4">
            <TextField
              label="In-flight limit (km/h)"
              type="number"
              inputMode="numeric"
              min={5}
              max={200}
              className="max-w-44"
              value={inFlight}
              onChange={(e) => setInFlight(e.target.value)}
              hint="The manufacturer’s figure. 14 m/s is 50 km/h."
              error={inFlightValid ? server.aerialInFlightKmh : 'Enter a whole speed from 5 to 200 km/h.'}
            />
            <TextField
              label="Take-off limit (km/h)"
              type="number"
              inputMode="numeric"
              min={5}
              max={200}
              className="max-w-44"
              value={takeoff}
              onChange={(e) => setTakeoff(e.target.value)}
              hint="Usually the lower of the two. 12 m/s is 43 km/h."
              error={
                !takeoffValid
                  ? 'Enter a whole speed from 5 to 200 km/h.'
                  : !orderValid
                    ? 'It cannot be above the in-flight limit.'
                    : server.aerialTakeoffKmh
              }
            />
            <TextField
              label="Flown at (m)"
              type="number"
              inputMode="numeric"
              min={1}
              max={180}
              className="max-w-40"
              value={height}
              onChange={(e) => setHeight(e.target.value)}
              hint="Height above ground, up to 180 m: the highest the forecast reaches."
              error={heightValid ? server.aerialHeightM : 'Enter a whole height from 1 to 180 m.'}
            />
          </div>
          <p className="text-sm text-muted">
            Above 120 m (400 ft) a shot is outside the Open Category and needs an operational authorisation from the
            CAA. CineScout holds no airspace data: check the venue against the NATS UAS restriction zone service, and
            allow 21 days for a restricted-airspace request.
          </p>
        </>
      )}
      <div className="flex justify-end">
        <Button type="submit" busy={busy} disabled={!valid}>
          Save
        </Button>
      </div>
    </form>
  )
}

function weatherSentence(settings: ProjectSettings): string {
  return `A shoot day raises an alert from a ${settings.rainAlertPercent}% chance of rain, or wind of ${settings.windAlertKmh} km/h.`
}

function WeatherForm({
  initial,
  busy,
  saved,
  error,
  onSubmit,
}: {
  initial: ProjectSettings
  busy: boolean
  saved: boolean
  error: unknown
  onSubmit: (rainAlertPercent: number, windAlertKmh: number) => void
}) {
  const [rain, setRain] = useState(String(initial.rainAlertPercent))
  const [wind, setWind] = useState(String(initial.windAlertKmh))
  const rainValue = Number(rain)
  const windValue = Number(wind)
  const rainValid = Number.isInteger(rainValue) && rainValue >= 1 && rainValue <= 100
  const windValid = Number.isInteger(windValue) && windValue >= 5 && windValue <= 200
  const server = fieldErrors(error)

  function submit(e: FormEvent) {
    e.preventDefault()
    if (rainValid && windValid) onSubmit(rainValue, windValue)
  }

  return (
    <form onSubmit={submit} aria-label="Weather watch settings" className="space-y-3" noValidate>
      {saved && !busy && (
        <p role="status" className="rounded-lg border-2 border-go-mid bg-go-wash px-3 py-2 text-sm text-go-ink">
          Saved. {weatherSentence(initial)}
        </p>
      )}
      <ErrorAlert error={error} />
      <div className="flex flex-wrap gap-4">
        <TextField
          label="Chance of rain (%)"
          type="number"
          inputMode="numeric"
          min={1}
          max={100}
          className="max-w-40"
          value={rain}
          onChange={(e) => setRain(e.target.value)}
          hint="From 1 to 100. The default is 60."
          error={rainValid ? server.rainAlertPercent : 'Enter a whole percentage from 1 to 100.'}
        />
        <TextField
          label="Wind (km/h)"
          type="number"
          inputMode="numeric"
          min={5}
          max={200}
          className="max-w-40"
          value={wind}
          onChange={(e) => setWind(e.target.value)}
          hint="From 5 to 200. The default is 40."
          error={windValid ? server.windAlertKmh : 'Enter a whole speed from 5 to 200 km/h.'}
        />
      </div>
      <div className="flex justify-end">
        <Button type="submit" busy={busy} disabled={!rainValid || !windValid}>
          Save
        </Button>
      </div>
    </form>
  )
}

function followUpSentence(days: number): string {
  return `An email is flagged for a follow-up after ${days === 1 ? '1 day' : `${days} days`} without an answer.`
}

function FollowUpForm({
  initial,
  busy,
  saved,
  error,
  onSubmit,
}: {
  initial: number
  busy: boolean
  saved: boolean
  error: unknown
  onSubmit: (days: number) => void
}) {
  const [value, setValue] = useState(String(initial))
  const days = Number(value)
  const valid = Number.isInteger(days) && days >= 1 && days <= 60
  const server = fieldErrors(error)

  function submit(e: FormEvent) {
    e.preventDefault()
    if (valid) onSubmit(days)
  }

  return (
    <form onSubmit={submit} aria-label="Follow-up settings" className="space-y-3" noValidate>
      {saved && !busy && (
        <p role="status" className="rounded-lg border-2 border-go-mid bg-go-wash px-3 py-2 text-sm text-go-ink">
          Saved. {followUpSentence(initial)}
        </p>
      )}
      <ErrorAlert error={error} />
      <TextField
        label="Days before a follow-up"
        type="number"
        inputMode="numeric"
        min={1}
        max={60}
        className="max-w-40"
        value={value}
        onChange={(e) => setValue(e.target.value)}
        hint="From 1 to 60. The default is 5."
        error={valid ? server.followUpDays : 'Enter a whole number of days from 1 to 60.'}
      />
      <div className="flex justify-end">
        <Button type="submit" busy={busy} disabled={!valid}>
          Save
        </Button>
      </div>
    </form>
  )
}

function MembersPanel({ project }: { project: Project }) {
  const { api } = useSession()
  const crew = useQuery({ queryKey: queryKeys.crew(project.id), queryFn: () => api.projects.crew(project.id) })
  const owner = project.role === 'OWNER'
  return (
    <div className="grid items-start gap-8 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <Section titleId="crew-heading" title="Members" eyebrow="Who is on this project" icon={Users}>
        {crew.isPending ? (
          <Spinner label="Loading the crew" />
        ) : crew.isError ? (
          <ErrorAlert error={crew.error} onRetry={() => crew.refetch()} />
        ) : (
          <ul aria-label="Members" className="space-y-3">
            {crew.data.members.map((member) => (
              <li key={member.userId}>
                <MemberRow project={project} member={member} />
              </li>
            ))}
          </ul>
        )}
      </Section>
      {owner && (
        <div className="space-y-8">
          <InviteForm project={project} />
          {crew.data && crew.data.invites.length > 0 && <OpenInvites project={project} invites={crew.data.invites} />}
        </div>
      )}
    </div>
  )
}

/** A change to the crew; afterwards the crew, the project (whose role may have changed) and the project list are fetched again. */
function useCrewChange<T, V = void>(projectId: string, mutationFn: (variables: V) => Promise<T>, onSuccess?: (result: T) => void) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: (result) => {
      queryClient.invalidateQueries({ queryKey: queryKeys.crew(projectId) })
      queryClient.invalidateQueries({ queryKey: queryKeys.project(projectId) })
      queryClient.invalidateQueries({ queryKey: queryKeys.projects, refetchType: 'none' })
      onSuccess?.(result)
    },
  })
}

const selectClass =
  'rounded-lg border border-line bg-paper px-2 py-1.5 text-sm font-semibold text-ink focus:ring-4 focus:ring-cue/25 focus:outline-none disabled:opacity-50'

function MemberRow({ project, member }: { project: Project; member: Member }) {
  const { api, user } = useSession()
  const navigate = useNavigate()
  const roleId = useId()
  const self = member.userId === user.id
  const owner = project.role === 'OWNER'
  const [confirming, setConfirming] = useState<'remove' | 'transfer' | null>(null)
  const setRole = useCrewChange(project.id, (role: ProjectRole) => api.projects.changeRole(project.id, member.userId, role))
  const remove = useCrewChange(
    project.id,
    () => api.projects.removeMember(project.id, member.userId),
    () => (self ? navigate('/projects', { replace: true }) : setConfirming(null)),
  )
  const transfer = useCrewChange(project.id, () => api.projects.transfer(project.id, member.userId), () => setConfirming(null))

  return (
    <Card className="space-y-3 p-4">
      <div className="flex flex-wrap items-center gap-4">
        <span aria-hidden className="flex size-11 shrink-0 items-center justify-center rounded-full bg-go-soft font-display text-lg text-go-ink">
          {member.displayName.slice(0, 1).toUpperCase()}
        </span>
        <div className="min-w-0 flex-1">
          <p className="font-display text-xl leading-tight">
            {member.displayName}
            {self && <span className="ml-2 font-script text-xs text-muted uppercase">(you)</span>}
          </p>
          <p className="truncate font-script text-sm text-muted">{member.email}</p>
          <p className="text-xs text-subtle">Joined {formatDate(member.joinedAt.slice(0, 10))}</p>
        </div>
        {owner && member.role !== 'OWNER' ? (
          <>
            <label htmlFor={roleId} className="sr-only">
              Role of {member.displayName}
            </label>
            <select
              id={roleId}
              value={member.role}
              disabled={setRole.isPending}
              onChange={(e) => setRole.mutate(e.target.value as ProjectRole)}
              className={selectClass}
            >
              <option value="EDITOR">Editor</option>
              <option value="VIEWER">Viewer</option>
            </select>
          </>
        ) : (
          <Stamp announce tone={member.role === 'OWNER' ? 'ink' : member.role === 'EDITOR' ? 'cue' : 'go'} className="text-sm">
            {roleLabels[member.role]}
          </Stamp>
        )}
      </div>
      <ErrorAlert error={setRole.error} />
      {confirming === 'remove' ? (
        <ConfirmDelete
          title={self ? `Leave “${project.title}”?` : `Remove ${member.displayName}?`}
          confirmLabel={self ? 'Leave project' : 'Remove from crew'}
          busy={remove.isPending}
          error={remove.error}
          onConfirm={() => remove.mutate()}
          onCancel={() => setConfirming(null)}
        >
          {self ? 'You lose access to it until the owner adds you again.' : 'They lose access to the project at once.'}
        </ConfirmDelete>
      ) : confirming === 'transfer' ? (
        <ConfirmDelete
          title={`Make ${member.displayName} the owner?`}
          confirmLabel="Hand ownership over"
          busy={transfer.isPending}
          error={transfer.error}
          onConfirm={() => transfer.mutate()}
          onCancel={() => setConfirming(null)}
        >
          You stay on as an editor; only they can then archive or delete the project and manage its crew.
        </ConfirmDelete>
      ) : (
        (owner ? member.role !== 'OWNER' : self) && (
          <div className="flex flex-wrap justify-end gap-2">
            {owner && (
              <Button variant="ghost" onClick={() => setConfirming('transfer')}>
                <Crown aria-hidden className="size-4" />
                Make owner
              </Button>
            )}
            <Button variant="ghost" onClick={() => setConfirming('remove')}>
              {self ? 'Leave project' : 'Remove'}
            </Button>
          </div>
        )
      )}
    </Card>
  )
}

function InviteForm({ project }: { project: Project }) {
  const { api } = useSession()
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<ProjectRole>('EDITOR')
  const [result, setResult] = useState<AddMemberResult | null>(null)
  const roleId = useId()
  const add = useCrewChange(project.id, () => api.projects.addMember(project.id, email.trim(), role), (added) => {
    setResult(added)
    setEmail('')
  })

  function submit(e: FormEvent) {
    e.preventDefault()
    setResult(null)
    add.mutate()
  }

  return (
    <Card className="space-y-4 p-5">
      <div className="space-y-1">
        <Eyebrow icon={UserPlus}>Bring someone on</Eyebrow>
        <h2 className="font-display text-2xl leading-none">Add to the crew</h2>
        <p className="text-sm text-muted">Someone with an account joins at once. For anyone else you get a link to send them.</p>
      </div>
      <form onSubmit={submit} className="space-y-3" noValidate>
        <ErrorAlert error={fieldErrors(add.error).email ? null : add.error} />
        <TextField label="Email" type="email" autoComplete="off" required value={email} onChange={(e) => setEmail(e.target.value)} error={fieldErrors(add.error).email} />
        <div className="space-y-1">
          <label htmlFor={roleId} className="block font-script text-[13px] font-bold tracking-[0.08em] text-ink uppercase">
            Role
          </label>
          <select id={roleId} value={role} onChange={(e) => setRole(e.target.value as ProjectRole)} className={`${selectClass} w-full py-2`}>
            <option value="EDITOR">Editor: {roleHints.EDITOR.toLowerCase()}</option>
            <option value="VIEWER">Viewer: {roleHints.VIEWER.toLowerCase()}</option>
          </select>
        </div>
        <Button type="submit" busy={add.isPending} disabled={!email.trim()} className="w-full">
          Add to crew
        </Button>
      </form>
      {result?.member && (
        <p role="status" className="rounded-lg border-2 border-go-mid bg-go-wash px-3 py-2 text-sm text-go-ink">
          {result.member.displayName} joined as {roleLabels[result.member.role].toLowerCase()}.
        </p>
      )}
      {result?.invite && <InviteLink invite={result.invite} />}
    </Card>
  )
}

/** The link of an invite just made: shown once, as only its hash is kept. */
function InviteLink({ invite }: { invite: Invite }) {
  const [copied, setCopied] = useState(false)
  const url = `${window.location.origin}/invite/${invite.token}`
  return (
    <div role="status" className="space-y-2 rounded-lg border-2 border-dashed border-cue bg-cue-wash p-3">
      <p className="text-sm text-ink">
        <strong>{invite.email}</strong> has no account yet. Send them this link; it works once, until {formatDate(invite.expiresAt.slice(0, 10))}.
        Copy it now: it is not shown again.
      </p>
      <div className="flex gap-2">
        <input readOnly value={url} aria-label="Invite link" onFocus={(e) => e.target.select()} className="min-w-0 flex-1 rounded-lg border border-line bg-paper px-2 py-1.5 font-mono text-xs" />
        <Button
          variant="secondary"
          onClick={() =>
            navigator.clipboard.writeText(url).then(
              () => setCopied(true),
              () => setCopied(false),
            )
          }
        >
          <Copy aria-hidden className="size-4" />
          {copied ? 'Copied' : 'Copy'}
        </Button>
      </div>
    </div>
  )
}

function OpenInvites({ project, invites }: { project: Project; invites: Crew['invites'] }) {
  return (
    <Card className="space-y-3 p-5">
      <div className="space-y-1">
        <Eyebrow icon={Link2}>Waiting to join</Eyebrow>
        <h2 className="font-display text-2xl leading-none">Open invites</h2>
      </div>
      <ul aria-label="Open invites" className="space-y-2">
        {invites.map((invite) => (
          <li key={invite.id}>
            <OpenInvite project={project} invite={invite} />
          </li>
        ))}
      </ul>
    </Card>
  )
}

function OpenInvite({ project, invite }: { project: Project; invite: Invite }) {
  const { api } = useSession()
  const revoke = useCrewChange(project.id, () => api.projects.revokeInvite(project.id, invite.id))
  return (
    <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line-soft pb-2 last:border-0">
      <div className="min-w-0">
        <p className="truncate text-sm font-semibold">{invite.email}</p>
        <p className="text-xs text-muted">
          {roleLabels[invite.role]} · until {formatDate(invite.expiresAt.slice(0, 10))}
        </p>
      </div>
      <Button variant="ghost" busy={revoke.isPending} onClick={() => revoke.mutate()} aria-label={`Withdraw the invite to ${invite.email}`}>
        Withdraw
      </Button>
      <ErrorAlert error={revoke.error} />
    </div>
  )
}
