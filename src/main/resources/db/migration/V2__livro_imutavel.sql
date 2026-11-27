-- O livro de movimentações é trilha de auditoria: depois de gravado, não muda e não some.
-- A regra fica no banco para valer mesmo contra um bug no código ou um UPDATE manual.
create function stock_movements_are_immutable() returns trigger as $$
begin
    raise exception 'stock_movements é imutável: corrija com um novo movimento (operação % recusada)', tg_op
        using errcode = 'restrict_violation';
end;
$$ language plpgsql;

create trigger trg_stock_movements_immutable
    before update or delete on stock_movements
    for each row execute function stock_movements_are_immutable();

-- TRUNCATE não dispara gatilho de linha; o gatilho de comando cobre o caso (os testes usam um usuário
-- com permissão de desabilitá-lo explicitamente ao limpar o banco).
create trigger trg_stock_movements_no_truncate
    before truncate on stock_movements
    for each statement execute function stock_movements_are_immutable();
