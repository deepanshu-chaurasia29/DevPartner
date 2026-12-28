export default function WorkspaceLink({ to, navigate, children, ...props }) {
  return <a {...props} href={to} onClick={event => {
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return
    event.preventDefault()
    navigate(to)
  }}>{children}</a>
}
