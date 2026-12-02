import { keepPreviousData, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Box, Button, Chip, Typography } from "@mui/material";
import {
  PersonAddRounded, GroupsRounded, EditRounded, BlockRounded, CheckCircleRounded, ToggleOnRounded,
  LocalShippingRounded, ForwardToInboxRounded,
} from "@mui/icons-material";
import type { ApiError } from "../../shared/api/httpClient";
import {
  fetchAdministeredUsers, fetchAssignableRoles, resendInvitation, restoreUserAccess, revokeUserAccess,
  type AdministeredUserView,
} from "../../shared/api/administrationApi";
import { describeApiError } from "../../shared/api/problemMessages";
import { useCompany } from "../../shared/company/CompanyContext";
import {
  ActionMenu, ActiveBadge, DataTable, FilterBar, PageHeader, Pagination, StatusChip,
  type DataTableColumn,
} from "../../shared/ui/components";
import { ACTIVE_FILTER_OPTIONS, activeParam, type ActiveFilter } from "../../shared/ui/masterActions";
import { ICON_TINTS } from "../../shared/ui/navConfig";
import { confirmDialog, notifyError, notifySuccess } from "../../lib/ui";
import { t } from "../../lib/i18n";
import { roleLabel } from "../../lib/enums";
import { fmtDate } from "../../lib/locale";
import { UserFormDrawer } from "./UserFormDrawer";

const PAGE_SIZE = 25;

interface AppliedFilters {
  search: string;
  active: ActiveFilter;
}

const DEFAULT_FILTERS: AppliedFilters = { search: "", active: "active" };

type ModalState = { mode: "invite" } | { mode: "edit"; user: AdministeredUserView } | null;

/**
 * Quién puede actuar en esta empresa y con qué roles.
 *
 * Lo que se lista son *membresías*, no cuentas: la misma persona puede aparecer en varias
 * empresas, y lo que se revoca aquí es su acceso a esta.
 *
 * La cuenta desactivada a nivel de instalación se enseña pero no se toca: explica por qué alguien
 * con membresía activa no puede entrar, y arreglarlo no es asunto de esta pantalla.
 */
export function UsersPage() {
  const { selected, hasPermission } = useCompany();
  const companyId = selected?.id ?? "";
  const canManage = hasPermission("iam.user:manage");
  const queryClient = useQueryClient();

  const [page, setPage] = useState(0);
  // Los filtros se aplican al momento: no hay borrador ni botón de aplicar.
  const [filters, setFiltersState] = useState<AppliedFilters>(DEFAULT_FILTERS);
  const setFilters = (next: AppliedFilters) => { setFiltersState(next); setPage(0); };
  const [modal, setModal] = useState<ModalState>(null);

  const usersQuery = useQuery({
    queryKey: ["admin-users", companyId, page, filters],
    queryFn: ({ signal }) =>
      fetchAdministeredUsers({
        companyId,
        page,
        size: PAGE_SIZE,
        sort: "fullName,asc",
        search: filters.search || undefined,
        active: activeParam(filters.active),
        signal,
      }),
    enabled: companyId !== "",
    placeholderData: keepPreviousData,
  });

  const rolesQuery = useQuery({
    queryKey: ["assignable-roles", companyId],
    queryFn: ({ signal }) => fetchAssignableRoles(companyId, signal),
    enabled: companyId !== "",
  });

  /** El código de rol traducido a su nombre. Un código crudo en una tabla de personas no le dice
   * nada a quien administra. */
  const roleName = (code: string) => roleLabel(code, rolesQuery.data?.find((role) => role.code === code)?.name);

  const refresh = () => void queryClient.invalidateQueries({ queryKey: ["admin-users", companyId] });

  async function toggleAccess(user: AdministeredUserView) {
    const confirmed = await confirmDialog({
      title: user.membershipActive
        ? t("¿Revocar el acceso de {{name}}?", { name: user.fullName })
        : t("¿Restaurar el acceso de {{name}}?", { name: user.fullName }),
      text: user.membershipActive
        ? t("Dejará de poder entrar a esta empresa. Se puede restaurar después.")
        : t("Volverá a poder entrar a esta empresa con los roles que tenía."),
      confirmLabel: user.membershipActive ? t("Revocar") : t("Restaurar"),
      dangerous: user.membershipActive,
    });
    if (!confirmed) return;

    try {
      if (user.membershipActive) await revokeUserAccess(companyId, user.membershipId);
      else await restoreUserAccess(companyId, user.membershipId);
      notifySuccess(user.membershipActive ? t("Acceso revocado") : t("Acceso restaurado"), user.fullName);
      refresh();
    } catch (error) {
      notifyError(t("No se pudo completar la acción"), describeApiError(error as ApiError));
    }
  }

  /** ADR-031: el correo de bienvenida otra vez, con un enlace nuevo para crear la contraseña. */
  async function resend(user: AdministeredUserView) {
    try {
      await resendInvitation(companyId, user.membershipId);
      notifySuccess(t("Invitación reenviada"), t("{{email}} recibirá un correo para crear su contraseña.", { email: user.email }));
      // La cuenta se crea y se vincula en segundo plano: un momento después la lista ya lo refleja.
      window.setTimeout(refresh, 2000);
    } catch (error) {
      notifyError(t("No se pudo reenviar la invitación"), describeApiError(error as ApiError));
    }
  }

  const columns: DataTableColumn<AdministeredUserView>[] = [
    {
      key: "person",
      header: t("Nombre"),
      render: (user) => (
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="body2" sx={{ fontWeight: 700, lineHeight: 1.3 }}>{user.fullName}</Typography>
          <Typography variant="caption" color="text.secondary">{user.email}</Typography>
        </Box>
      ),
    },
    {
      key: "roles",
      header: t("Roles"),
      render: (user) => (
        <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.5 }}>
          {user.roleCodes.map((code) => (
            <Chip key={code} size="small" variant="outlined" label={roleName(code)} />
          ))}
          {/* Un rol de organización alcanza a todas las empresas: decirlo evita que alguien
              intente quitarlo desde aquí y no entienda por qué no se puede. */}
          {user.organizationWide && (
            <Chip size="small" color="info" label={t("Organización")} />
          )}
        </Box>
      ),
    },
    {
      // ADR-018: un usuario de transportista solo entra al portal; decirlo en la lista evita que
      // alguien le busque roles de oficina que nunca podrá tener.
      key: "carrier",
      header: t("Transportista"),
      render: (user) => user.carrierId
        ? (
          <Box sx={{ display: "grid", gap: 0.25, justifyItems: "start" }}>
            <Chip size="small" color="info" variant="outlined" icon={<LocalShippingRounded />} label={user.carrierName ?? t("Transportista")} />
            {/* ADR-044: un conductor del transportista ve solo los viajes de su conductor de flota. */}
            {user.driverId && (
              <Typography variant="caption" color="text.secondary">
                {t("Conductor: {{name}}", { name: user.driverName ?? t("sin nombre") })}
              </Typography>
            )}
          </Box>
        )
        : <Typography variant="caption" color="text.secondary">{t("Oficina")}</Typography>,
    },
    { key: "since", header: t("Desde"), render: (user) => fmtDate(user.createdAt) },
    {
      key: "status",
      header: t("Estado"),
      render: (user) => (
        <Box sx={{ display: "flex", gap: 0.5, flexWrap: "wrap" }}>
          <ActiveBadge active={user.membershipActive} />
          {/* La cuenta desactivada a nivel de instalación explica por qué alguien con membresía
              activa no puede entrar. Se enseña; no se toca desde aquí. */}
          {!user.userActive && <StatusChip label={t("Cuenta deshabilitada")} tone="overdue" />}
          {/* ADR-031: sin cuenta de acceso no puede entrar; «Reenviar invitación» se la crea. */}
          {user.userActive && user.accountLinked === false && (
            <StatusChip label={t("Sin cuenta de acceso")} tone="inProgress" />
          )}
        </Box>
      ),
    },
  ];

  if (canManage) {
    columns.push({
      key: "actions",
      header: t("Acciones"),
      actions: true,
      render: (user) => (
        <ActionMenu
          items={[
            { key: "edit", label: t("Editar"), icon: <EditRounded />, onSelect: () => setModal({ mode: "edit", user }) },
            ...(user.membershipActive && user.userActive && !user.organizationWide
              ? [{
                  key: "resend",
                  label: t("Reenviar invitación"),
                  icon: <ForwardToInboxRounded />,
                  onSelect: () => void resend(user),
                }]
              : []),
            {
              key: "access",
              label: user.membershipActive ? t("Revocar acceso") : t("Restaurar acceso"),
              icon: user.membershipActive ? <BlockRounded /> : <CheckCircleRounded />,
              dangerous: user.membershipActive,
              divider: true,
              onSelect: () => void toggleAccess(user),
            },
          ]}
        />
      ),
    });
  }

  const pageData = usersQuery.data;

  return (
    <>
      <PageHeader
        icon={<GroupsRounded />}
        tint={ICON_TINTS["/settings/users"]}
        title={t("Usuarios y accesos")}
        subtitle={t("Quién puede actuar en esta empresa y con qué roles.")}
        onRefresh={refresh}
        refreshing={usersQuery.isFetching}
        actions={canManage && (
          <Button variant="contained" startIcon={<PersonAddRounded />} onClick={() => setModal({ mode: "invite" })}>
            {t("Invitar")}
          </Button>
        )}
      />

      <FilterBar
        value={filters}
        defaults={DEFAULT_FILTERS}
        onChange={setFilters}
        fields={[
          // Un solo cuadro sobre nombre y correo: así es como se busca a una persona.
          { type: "search", key: "search", placeholder: t("Nombre o correo"), width: 260 },
          { type: "select", key: "active", label: t("Estado"), icon: <ToggleOnRounded />,
            options: ACTIVE_FILTER_OPTIONS.map((o) => ({ id: o.value, label: t(o.label) })) },
        ]}
      />

      <DataTable
        columns={columns}
        rows={pageData?.content ?? []}
        total={pageData?.totalElements}
        rowKey={(user) => user.membershipId}
        isLoading={usersQuery.isPending}
        error={usersQuery.isError ? describeApiError(usersQuery.error as ApiError) : null}
        onRetry={() => void usersQuery.refetch()}
        emptyTitle={t("Sin usuarios")}
        emptyMessage={t("Invita a alguien o ajusta los filtros.")}
        footer={pageData ? <Pagination page={pageData} onPageChange={setPage} /> : undefined}
      />

      {modal && (
        <UserFormDrawer
          companyId={companyId}
          user={modal.mode === "edit" ? modal.user : null}
          onClose={() => setModal(null)}
          onSaved={(invited) => {
            setModal(null);
            if (!invited) notifySuccess(t("Registro actualizado"));
            // ADR-031: el correo de bienvenida va solo a quien no tenía cuenta; quien ya la tenía entra
            // con su contraseña de siempre.
            else if (invited.accountLinked) {
              notifySuccess(t("Acceso otorgado"), t("{{email}} ya tenía cuenta: entra con su contraseña de siempre.", { email: invited.email }));
            } else {
              notifySuccess(t("Invitación enviada"), t("{{email}} recibirá un correo para crear su contraseña.", { email: invited.email }));
            }
            refresh();
          }}
        />
      )}
    </>
  );
}
